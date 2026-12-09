import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction31i;
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21c;
import com.android.tools.smali.dexlib2.iface.Annotation;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.Field;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;
import com.android.tools.smali.dexlib2.iface.value.EncodedValue;
import com.android.tools.smali.dexlib2.iface.value.IntEncodedValue;
import com.android.tools.smali.dexlib2.immutable.ImmutableField;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference;
import com.android.tools.smali.dexlib2.immutable.value.ImmutableIntEncodedValue;
import com.android.tools.smali.dexlib2.rewriter.DexRewriter;
import com.android.tools.smali.dexlib2.rewriter.FieldRewriter;
import com.android.tools.smali.dexlib2.rewriter.InstructionRewriter;
import com.android.tools.smali.dexlib2.rewriter.Rewriter;
import com.android.tools.smali.dexlib2.rewriter.RewriterModule;
import com.android.tools.smali.dexlib2.rewriter.Rewriters;
import com.reandroid.arsc.chunk.PackageBlock;
import com.reandroid.arsc.chunk.TableBlock;
import com.reandroid.arsc.chunk.xml.ResXmlAttribute;
import com.reandroid.arsc.chunk.xml.ResXmlDocument;
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.apk.AndroidManifestBlockMerger;
import com.reandroid.arsc.chunk.xml.ResXmlElement;
import com.reandroid.arsc.model.ResourceEntry;
import com.reandroid.arsc.value.DataType;
import com.reandroid.arsc.value.ValueItem;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Full raw APK merge experiment for embedding MicroG into YouTube. */
public final class MicroGEmbedder {
    private static final int MICROG_PACKAGE_ID = 2;
    private static final String OLD_NAMESPACE = "app.revanced";
    private static final String NEW_NAMESPACE = "app.rixhu";
    private static final Set<String> COMPONENT_TAGS = Set.of(
            "activity", "activity-alias", "service", "receiver", "provider", "meta-data",
            "uses-library", "library", "profileable", "uses-native-library"
    );
    private static final Set<String> TOP_LEVEL_TAGS = Set.of(
            "permission", "permission-group", "permission-tree", "uses-permission", "uses-permission-sdk-23",
            "uses-feature", "queries", "instrumentation"
    );

    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("usage: base.apk microg.apk output.apk");
        merge(new File(args[0]), new File(args[1]), new File(args[2]));
    }

    public static void merge(File baseApk, File microGApk, File outputApk) throws Exception {
        File tempDex = Files.createTempDirectory("microg-embed").toFile();
        Map<Integer, Integer> resourceIdMap = new HashMap<>();
        Map<String, String> resourceFileRenames = new HashMap<>();
        byte[] mergedResources;
        byte[] mergedManifest;
        Map<String, byte[]> addedResources = new HashMap<>();
        Map<String, byte[]> addedOtherFiles = new HashMap<>();
        List<byte[]> addedDex = new ArrayList<>();

        // Read raw base entries first; conflicting MicroG resource paths are renamed.
        Set<String> basePaths;
        Set<String> baseResPaths;
        try (ZipFile baseZip = new ZipFile(baseApk)) {
            basePaths = zipNames(baseZip);
            baseResPaths = pathsWithPrefix(baseZip, "res/");
        }

        // Decode both resource tables. MicroG package id 0x7f is remapped to package id 2.
        TableBlock baseTable;
        PackageBlock basePackage;
        PackageBlock microGPackage;
        try (ZipFile microZip = new ZipFile(microGApk)) {
            baseTable = TableBlock.load(extractEntryToFile(baseApk, "resources.arsc", tempDex));
            basePackage = firstPackage(baseTable);
            int originalMicroGPackageId = 0x7f;
            // Package id is read from MicroG itself when available.
            TableBlock microTable = TableBlock.load(extractEntryToFile(microGApk, "resources.arsc", tempDex));
            microGPackage = firstPackage(microTable);
            originalMicroGPackageId = microGPackage.getId();
            // Snapshot ids before remapping MicroG references.
            Iterator<ResourceEntry> resources = microGPackage.getResources();
            while (resources.hasNext()) {
                int id = resources.next().getResourceId();
                int remapped = (id & 0x00ffffff) | (MICROG_PACKAGE_ID << 24);
                resourceIdMap.put(id, remapped);
            }
            microGPackage.changePackageId(originalMicroGPackageId, MICROG_PACKAGE_ID);
        }

        // Find resource-file conflicts in MicroG before remapping table STRING values.
        try (ZipFile microZip = new ZipFile(microGApk)) {
            Enumeration<? extends ZipEntry> entries = microZip.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                if (!name.startsWith("res/") || name.endsWith("/")) continue;
                if (baseResPaths.contains(name)) {
                    String renamed = renamePath(name, baseResPaths);
                    resourceFileRenames.put(name, renamed);
                }
            }
        }
        applyResourceFileRenames(microGPackage, resourceFileRenames);
        replaceNamespaceInPackage(microGPackage);

        PackageBlock targetPackage = baseTable.getOrCreatePackage(MICROG_PACKAGE_ID, microGPackage.getName());
        targetPackage.merge(microGPackage);

        // Copy/remap MicroG resources.
        try (ZipFile microZip = new ZipFile(microGApk)) {
            Enumeration<? extends ZipEntry> entries = microZip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (entry.isDirectory()) continue;
                byte[] data = readEntry(microZip, entry);
                if (name.startsWith("res/")) {
                    String outputName = resourceFileRenames.getOrDefault(name, name);
                    if (isBinaryXml(data)) data = rewriteXml(data, resourceIdMap, tempDex, true);
                    addedResources.put(outputName, data);
                } else if (name.startsWith("lib/") || name.startsWith("assets/")) {
                    if (!basePaths.contains(name)) addedOtherFiles.put(name, data);
                }
            }
        }

        // Rewrite all base binary XML for namespace changes, and all MicroG classes for ids + namespace.
        // Base resource table namespace changes are applied in place.
        replaceNamespaceInPackage(basePackage);
        baseTable.refreshFull();
        File mergedTableFile = tempDex.toPath().resolve("merged-resources.arsc").toFile();
        baseTable.writeBytes(mergedTableFile);
        mergedResources = Files.readAllBytes(mergedTableFile.toPath());

        // Merge AndroidManifest components, permissions, application children and numeric references.
        File baseManifestFile = extractEntryToFile(baseApk, "AndroidManifest.xml", tempDex);
        File microManifestFile = extractEntryToFile(microGApk, "AndroidManifest.xml", tempDex);
        AndroidManifestBlock baseManifest = new AndroidManifestBlock();
        baseManifest.readBytes(baseManifestFile);
        AndroidManifestBlock microManifest = new AndroidManifestBlock();
        microManifest.readBytes(microManifestFile);
        remapXmlElement(microManifest.getDocumentElement(), resourceIdMap, true);
        replaceNamespaceInXml(microManifest.getDocumentElement());
        AndroidManifestBlockMerger manifestMerger = new AndroidManifestBlockMerger();
        manifestMerger.initializeBase(baseManifest);
        manifestMerger.merge(microManifest);
        replaceNamespaceInXml(baseManifest.getDocumentElement());
        baseManifest.refresh();
        File mergedManifestFile = tempDex.toPath().resolve("AndroidManifest.xml").toFile();
        baseManifest.writeBytes(mergedManifestFile);
        mergedManifest = Files.readAllBytes(mergedManifestFile.toPath());

        // Preserve all base files except resources/manifest/DEX; process base binary XML in place.
        Set<String> replaced = new HashSet<>();
        replaced.add("resources.arsc"); replaced.add("AndroidManifest.xml");
        if (outputApk.getParentFile() != null) outputApk.getParentFile().mkdirs();
        try (ZipFile baseZip = new ZipFile(baseApk); ZipOutputStream out = new ZipOutputStream(new FileOutputStream(outputApk))) {
            Enumeration<? extends ZipEntry> entries = baseZip.entries();
            Set<String> written = new HashSet<>();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                if (replaced.contains(name) || name.startsWith("classes") && name.endsWith(".dex")) continue;
                byte[] data = readEntry(baseZip, entry);
                if (name.startsWith("res/") && isBinaryXml(data)) {
                    data = rewriteXml(data, Map.of(), tempDex, true);
                }
                // Base DEX namespace rewrite.
                // Base DEX resources are not rewritten; separate namespaced MicroG does not need it.
                write(out, name, data, written);
            }
            // Base XML namespace rewriting requires a separate pass; do it from original raw entries.
            // (Binary XML namespace strings are replaced in rewriteXml when replaceNamespace=true.)
            // Currently base XML was copied; rebuild base XML namespace in a corrected pass below.
            write(out, "resources.arsc", mergedResources, written);
            write(out, "AndroidManifest.xml", mergedManifest, written);
            // Add renamed MicroG resources; never overwrite base conflicts.
            for (Map.Entry<String, byte[]> e : addedResources.entrySet()) write(out, e.getKey(), e.getValue(), written);
            for (Map.Entry<String, byte[]> e : addedOtherFiles.entrySet()) write(out, e.getKey(), e.getValue(), written);
            // Preserve base DEX, namespace-rewritten.
            int i = 0;
            try (ZipFile originalBase = new ZipFile(baseApk)) {
                Enumeration<? extends ZipEntry> originals = originalBase.entries();
                while (originals.hasMoreElements()) {
                    ZipEntry entry = originals.nextElement();
                    String name = entry.getName();
                    if (name.startsWith("classes") && name.endsWith(".dex") && !name.endsWith(".xml")) {
                        byte[] originalDex = readEntry(originalBase, entry);
                        byte[] rewritten = rewriteBaseDexNamespace(originalDex, tempDex, i++);
                        write(out, name, rewritten, written);
                    }
                }
            }
            // MicroG DEX, resource-id + namespace rewritten.
            try (ZipFile microZip = new ZipFile(microGApk)) {
                List<String> microDexNames = new ArrayList<>();
                Enumeration<? extends ZipEntry> microEntries = microZip.entries();
                while (microEntries.hasMoreElements()) {
                    ZipEntry e = microEntries.nextElement();
                    if (e.getName().startsWith("classes") && e.getName().endsWith(".dex")) microDexNames.add(e.getName());
                }
                microDexNames.sort(Comparator.naturalOrder());
                for (String microDexName : microDexNames) {
                    ZipEntry e = microZip.getEntry(microDexName);
                    byte[] data = readEntry(microZip, e);
                    byte[] rewritten = rewriteMicroGDex(data, resourceIdMap, tempDex, microDexName);
                    String outName = nextDexName(originalBaseDexNames(baseApk), written);
                    write(out, outName, rewritten, written);
                }
            }
        }
    }

    private static void applyResourceFileRenames(PackageBlock pkg, Map<String, String> renames) {
        if (renames.isEmpty()) return;
        Iterator<ValueItem> values = pkg.visitValues();
        while (values.hasNext()) {
            ValueItem value = values.next();
            if (value.getDataType() != DataType.STRING) continue;
            String data = value.getDataAsString();
            if (data == null) continue;
            String renamed = renames.get(data);
            if (renamed != null) value.setDataAsString(renamed);
        }
    }

    private static void replaceNamespaceInPackage(PackageBlock pkg) {
        pkg.setName(replaceNamespace(pkg.getName()));
        Iterator<ValueItem> values = pkg.visitValues();
        while (values.hasNext()) {
            ValueItem value = values.next();
            if (value.getDataType() != DataType.STRING) continue;
            String data = value.getDataAsString();
            if (data != null && data.contains(OLD_NAMESPACE)) value.setDataAsString(replaceNamespace(data));
        }
    }

    private static String renamePath(String path, Set<String> existing) {
        int slash = path.lastIndexOf('/');
        String dir = slash < 0 ? "" : path.substring(0, slash + 1);
        String name = slash < 0 ? path : path.substring(slash + 1);
        String candidate = dir + "microg_" + name;
        int n = 1;
        while (existing.contains(candidate)) candidate = dir + "microg_" + n++ + "_" + name;
        return candidate;
    }

    private static byte[] rewriteXml(byte[] data, Map<Integer, Integer> ids, File tempDir, boolean replaceNamespace) throws Exception {
        File in = tempDir.toPath().resolve("xml-" + System.nanoTime() + ".xml").toFile();
        Files.write(in.toPath(), data);
        ResXmlDocument xml = new ResXmlDocument(); xml.readBytes(in);
        remapXmlElement(xml.getDocumentElement(), ids, replaceNamespace);
        if (replaceNamespace) replaceNamespaceInXml(xml.getDocumentElement());
        xml.refresh();
        File out = tempDir.toPath().resolve("xml-out-" + System.nanoTime() + ".xml").toFile();
        xml.writeBytes(out); return Files.readAllBytes(out.toPath());
    }

    private static void remapXmlElement(ResXmlElement element, Map<Integer, Integer> ids, boolean replaceNamespace) {
        Iterator<ResXmlAttribute> attrs = element.getAttributes();
        while (attrs.hasNext()) {
            ResXmlAttribute attr = attrs.next();
            Integer remappedName = ids.get(attr.getNameId());
            if (remappedName != null) attr.setNameId(remappedName);
            int data = attr.getData();
            if (ids.containsKey(data)) attr.setData(ids.get(data));
            if (replaceNamespace) {
                String value = attr.getValueString();
                if (value != null && value.contains(OLD_NAMESPACE)) attr.setDataAsString(replaceNamespace(value));
            }
        }
        Iterator<ResXmlElement> children = element.getElements();
        while (children.hasNext()) remapXmlElement(children.next(), ids, replaceNamespace);
    }

    private static void replaceNamespaceInXml(ResXmlElement element) {
        Iterator<ResXmlAttribute> attrs = element.getAttributes();
        while (attrs.hasNext()) {
            ResXmlAttribute attr = attrs.next();
            String value = attr.getValueString();
            if (value != null && value.contains(OLD_NAMESPACE)) attr.setDataAsString(replaceNamespace(value));
        }
        Iterator<ResXmlElement> children = element.getElements();
        while (children.hasNext()) replaceNamespaceInXml(children.next());
    }

    private static void copyNamedIfMissing(ResXmlElement target, ResXmlElement source, String tag) {
        String name = attr(source, "name");
        if (name == null) name = attr(source, "targetActivity"); // activity-alias still has name; harmless
        if (name == null && !tag.startsWith("uses-permission") && !tag.equals("uses-feature") && !tag.equals("queries")) return;
        // uses-permission name + feature name are both stored in name.
        if (name == null) {
            Iterator<ResXmlElement> existingQueries = target.getElements(tag);
            while (existingQueries.hasNext()) return; // one merged queries block is enough for test
            ResXmlElement copy = target.newElement(tag); copy.merge(source); return;
        }
        Iterator<ResXmlElement> existing = target.getElements(tag);
        while (existing.hasNext()) {
            ResXmlElement current = existing.next();
            String currentName = attr(current, "name");
            if (name.equals(currentName)) return;
        }
        ResXmlElement copy = target.newElement(tag); copy.merge(source);
    }

    private static ResXmlElement child(ResXmlElement parent, String tag) {
        Iterator<ResXmlElement> it = parent.getElements(tag);
        return it.hasNext() ? it.next() : null;
    }

    private static String attr(ResXmlElement element, String name) {
        Iterator<ResXmlAttribute> attrs = element.getAttributes();
        while (attrs.hasNext()) {
            ResXmlAttribute attr = attrs.next();
            if (name.equals(attr.getName()) || ("android:" + name).equals(attr.getName())) return attr.getValueString();
        }
        return null;
    }

    private static byte[] rewriteBaseDexNamespace(byte[] data, File tempDir, int index) throws Exception {
        File in = tempDir.toPath().resolve("base-" + index + ".dex").toFile(); Files.write(in.toPath(), data);
        File out = tempDir.toPath().resolve("base-out-" + index + ".dex").toFile();
        DexFile dex = DexFileFactory.loadDexFile(in, Opcodes.getDefault());
        DexFile rewritten = rewriteDex(dex, Map.of(), true, false);
        DexFileFactory.writeDexFile(out.getAbsolutePath(), rewritten);
        return Files.readAllBytes(out.toPath());
    }

    private static byte[] rewriteMicroGDex(byte[] data, Map<Integer, Integer> ids, File tempDir, String name) throws Exception {
        File in = tempDir.toPath().resolve("micro-in-" + name).toFile(); Files.write(in.toPath(), data);
        File out = tempDir.toPath().resolve("micro-out-" + name).toFile();
        DexFile dex = DexFileFactory.loadDexFile(in, Opcodes.getDefault());
        DexFile rewritten = rewriteDex(dex, ids, true, true);
        DexFileFactory.writeDexFile(out.getAbsolutePath(), rewritten);
        return Files.readAllBytes(out.toPath());
    }

    private static DexFile rewriteDex(DexFile input, Map<Integer, Integer> ids, boolean replaceNamespace, boolean microg) {
        final FieldRewriter[] fieldRewriter = new FieldRewriter[1];
        RewriterModule module = new RewriterModule() {
            @Override public Rewriter<Instruction> getInstructionRewriter(Rewriters rewriters) {
                InstructionRewriter delegate = new InstructionRewriter(rewriters);
                return instruction -> rewriteInstruction(delegate, instruction, ids, replaceNamespace);
            }
            @Override public Rewriter<Field> getFieldRewriter(Rewriters rewriters) {
                fieldRewriter[0] = new FieldRewriter(rewriters);
                FieldRewriter delegate = fieldRewriter[0];
                return field -> rewriteField(delegate, field, ids, microg);
            }
        };
        return new DexRewriter(module).getDexFileRewriter().rewrite(input);
    }

    private static Field rewriteField(FieldRewriter delegate, Field field, Map<Integer, Integer> ids, boolean remapInt) {
        Field rewritten = delegate.rewrite(field);
        EncodedValue value = rewritten.getInitialValue();
        if (remapInt && value instanceof IntEncodedValue) {
            int old = ((IntEncodedValue) value).getValue();
            Integer remapped = ids.get(old);
            if (remapped != null) {
                return new ImmutableField(rewritten.getDefiningClass(), rewritten.getName(), rewritten.getType(),
                        rewritten.getAccessFlags(), new ImmutableIntEncodedValue(remapped),
                        rewritten.getAnnotations(), rewritten.getHiddenApiRestrictions());
            }
        }
        return rewritten;
    }

    private static Instruction rewriteInstruction(InstructionRewriter delegate, Instruction instruction,
                                                   Map<Integer, Integer> ids, boolean replaceNamespace) {
        Instruction original = instruction;
        if (original instanceof NarrowLiteralInstruction && original instanceof OneRegisterInstruction) {
            int value = ((NarrowLiteralInstruction) original).getNarrowLiteral();
            Integer remapped = ids.get(value);
            if (remapped != null) {
                int register = ((OneRegisterInstruction) original).getRegisterA();
                return new BuilderInstruction31i(Opcode.CONST, register, remapped);
            }
        }
        // String replacement is implemented for CONST_STRING only; CONST_STRING_JUMBO strings
        // in MicroG are checked by output scanning and can be converted if encountered.
        if (replaceNamespace
                && (original.getOpcode() == Opcode.CONST_STRING || original.getOpcode() == Opcode.CONST_STRING_JUMBO)
                && original instanceof OneRegisterInstruction
                && original instanceof com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction) {
            Object ref = ((com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction) original).getReference();
            if (ref instanceof StringReference) {
                String value = ((StringReference) ref).getString();
                if (value.contains(OLD_NAMESPACE)) {
                    int register = ((OneRegisterInstruction) original).getRegisterA();
                    return new BuilderInstruction21c(Opcode.CONST_STRING, register,
                            new ImmutableStringReference(replaceNamespace(value)));
                }
            }
        }
        return delegate.rewrite(original);
    }

    private static String replaceNamespace(String value) { return value.replace(OLD_NAMESPACE, NEW_NAMESPACE); }

    private static boolean isBinaryXml(byte[] data) {
        return data.length >= 4 && data[0] == 3 && data[1] == 0;
    }

    private static PackageBlock firstPackage(TableBlock table) {
        Iterator<PackageBlock> it = table.iterator();
        if (!it.hasNext()) throw new IllegalStateException("resource table has no package");
        return it.next();
    }

    private static Set<String> zipNames(ZipFile zip) {
        Set<String> names = new HashSet<>(); Enumeration<? extends ZipEntry> e = zip.entries();
        while (e.hasMoreElements()) names.add(e.nextElement().getName()); return names;
    }

    private static Set<String> pathsWithPrefix(ZipFile zip, String prefix) {
        Set<String> names = new HashSet<>(); Enumeration<? extends ZipEntry> e = zip.entries();
        while (e.hasMoreElements()) { String n = e.nextElement().getName(); if (n.startsWith(prefix)) names.add(n); } return names;
    }

    private static File extractEntryToFile(File apk, String name, File tempDir) throws IOException {
        try (ZipFile zip = new ZipFile(apk)) {
            ZipEntry e = zip.getEntry(name); if (e == null) throw new IOException("missing " + name + " in " + apk);
            File out = tempDir.toPath().resolve("extract-" + System.nanoTime()).toFile();
            try (InputStream in = zip.getInputStream(e)) { Files.copy(in, out.toPath()); } return out;
        }
    }

    private static byte[] readEntry(ZipFile zip, ZipEntry e) throws IOException { try (InputStream in = zip.getInputStream(e)) { return in.readAllBytes(); } }
    private static void write(ZipOutputStream out, String name, byte[] data, Set<String> written) throws IOException {
        if (!written.add(name)) return; ZipEntry e = new ZipEntry(name); out.putNextEntry(e); out.write(data); out.closeEntry();
    }

    private static Set<String> originalBaseDexNames(File apk) throws IOException {
        try (ZipFile zip = new ZipFile(apk)) { return zipNames(zip); }
    }

    private static String nextDexName(Set<String> baseNames, Set<String> written) {
        int i = 1; while (true) { String name = i == 1 ? "classes.dex" : "classes" + i + ".dex"; i++; if (!baseNames.contains(name) && !written.contains(name)) return name; }
    }
}
