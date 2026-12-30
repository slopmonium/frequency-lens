package net.blumonium.frequencylens.apicheck;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Build tool, never shipped: checks that every GregTech class, method and field the mod's jar uses exists in a
 * given GregTech version. The mod compiles against one version only, and a call that another version lacks
 * would otherwise show up as a NoSuchMethodError in game.
 *
 * <pre>
 * check &lt;mod jar&gt; &lt;GregTech jar it is compiled against&gt; &lt;other GregTech jar or API listing&gt;...
 * dump &lt;GregTech jar&gt; &lt;API listing to write (.txt.gz)&gt;
 * </pre>
 */
public final class ApiCheck {
    private static final List<String> CHECKED = List.of("com/gregtechceu/", "com/lowdragmc/", "com/tterrag/", "dev/toma/");
    /** What the mod looks up by name; keep in step with the getDeclared... calls, the mixins and the adapters. */
    private static final List<String> BY_NAME = List.of(
            "com/gregtechceu/gtceu/api/recipe/RecipeFailureReason",
            "com/gregtechceu/gtceu/common/data/GTParallelTypes",
            "com/gregtechceu/gtceu/common/machine/multiblock/electric/research/AlwaysActiveComputationMachine",
            "com/gregtechceu/gtceu/api/machine/trait/RecipeLogic matchRecipe(",
            "com/gregtechceu/gtceu/api/pattern/BlockPattern blockMatches:",
            "com/gregtechceu/gtceu/api/pattern/BlockPattern centerOffset:",
            "com/gregtechceu/gtceu/api/pattern/BlockPattern setActualRelativeOffset(",
            "com/gregtechceu/gtceu/common/cover/ender/AbstractEnderLinkCover colorStr:",
            "com/gregtechceu/gtceu/common/cover/ender/AbstractEnderLinkCover getEntry(",
            "com/gregtechceu/gtceu/common/cover/ender/EnderFluidLinkCover getEntry(",
            "com/gregtechceu/gtceu/common/cover/ender/EnderFluidLinkCover transfer(",
            "com/gregtechceu/gtceu/common/cover/ender/EnderItemLinkCover storage:",
            "com/gregtechceu/gtceu/common/cover/ender/EnderItemLinkCover transfer(",
            "com/gregtechceu/gtceu/common/machine/multiblock/electric/CleanroomMachine cleanAmount:",
            "com/gregtechceu/gtceu/common/machine/multiblock/electric/FusionReactorMachine heat:",
            "com/gregtechceu/gtceu/common/machine/multiblock/electric/LargeMinerMachine drillingFluidConsumePerTick:",
            "com/gregtechceu/gtceu/common/machine/multiblock/electric/research/HPCAMachine temperature:",
            "com/gregtechceu/gtceu/common/machine/multiblock/primitive/CharcoalPileIgniterMachine hasAir:");

    /** A class's parents, and its members as "name(descriptor)" or "name:descriptor" with their access flags. */
    private record Api(List<String> parents, Map<String, Integer> members) {
    }

    private ApiCheck() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length == 3 && args[0].equals("dump")) {
            write(read(Path.of(args[1])), Path.of(args[2]));
            return;
        }
        if (args.length < 3 || !args[0].equals("check")) {
            throw new IllegalArgumentException("See the class comment for the arguments");
        }
        boolean failed = false;
        Map<String, Api> compiled = read(Path.of(args[2]));
        for (int i = 2; i < args.length; i++) {
            Path version = Path.of(args[i]);
            Map<String, Set<String>> problems = check(Path.of(args[1]), i == 2 ? compiled : read(version), compiled);
            System.out.println(version.getFileName() + ": " + (problems.isEmpty() ? "everything the mod uses exists"
                    : problems.size() + " missing or changed"));
            problems.forEach((what, where) -> System.out.println("  " + what + "\n    used at " + String.join(", ", where)));
            failed |= !problems.isEmpty();
        }
        if (failed) {
            System.exit(1);
        }
    }

    // ---- reading a GregTech version ----------------------------------------------------------------

    private static Map<String, Api> read(Path path) throws IOException {
        Map<String, Api> classes = new TreeMap<>();
        try (InputStream in = Files.newInputStream(path)) {
            if (path.toString().endsWith(".gz")) {
                readListing(in, classes);
            } else {
                readJar(in, classes);
            }
        }
        if (classes.isEmpty()) {
            throw new IOException("No GregTech classes in " + path);
        }
        return classes;
    }

    private static void readJar(InputStream in, Map<String, Api> classes) throws IOException {
        ZipInputStream zip = new ZipInputStream(in);
        for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
            if (entry.getName().endsWith(".jar")) {
                readJar(zip, classes); // LDLib and the other libraries sit inside GregTech's jar
            } else if (entry.getName().endsWith(".class") && isChecked(entry.getName())) {
                Api read = new Api(new ArrayList<>(), new TreeMap<>());
                String[] name = new String[1];
                new ClassReader(zip.readAllBytes()).accept(new ClassVisitor(Opcodes.ASM9) {
                    @Override
                    public void visit(int version, int access, String self, String signature, String parent, String[] interfaces) {
                        name[0] = self;
                        read.parents.add(parent);
                        read.parents.addAll(List.of(interfaces));
                    }

                    @Override
                    public MethodVisitor visitMethod(int access, String self, String descriptor, String signature, String[] exceptions) {
                        if ((access & Opcodes.ACC_SYNTHETIC) == 0 || !self.startsWith("lambda$")) {
                            read.members.put(self + descriptor, access);
                        }
                        return null;
                    }

                    @Override
                    public FieldVisitor visitField(int access, String self, String descriptor, String signature, Object value) {
                        read.members.put(self + ":" + descriptor, access);
                        return null;
                    }
                }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                classes.putIfAbsent(name[0], read);
            }
        }
    }

    private static void readListing(InputStream in, Map<String, Api> classes) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(new GZIPInputStream(in), StandardCharsets.UTF_8));
        Api api = null;
        for (String line = reader.readLine(); line != null; line = reader.readLine()) {
            String[] parts = line.trim().split(" ");
            if (line.startsWith(" ")) {
                api.members.put(parts[1], Integer.parseInt(parts[0]));
            } else {
                api = new Api(List.of(parts).subList(1, parts.length), new TreeMap<>());
                classes.put(parts[0], api);
            }
        }
    }

    private static void write(Map<String, Api> classes, Path path) throws IOException {
        try (PrintWriter out = new PrintWriter(new OutputStreamWriter(
                new GZIPOutputStream(Files.newOutputStream(path)), StandardCharsets.UTF_8))) {
            classes.forEach((name, api) -> {
                out.print(name + " " + String.join(" ", api.parents) + "\n");
                api.members.forEach((member, access) -> out.print(" " + access + " " + member + "\n"));
            });
        }
    }

    // ---- checking the mod against it ---------------------------------------------------------------

    private static Map<String, Set<String>> check(Path mod, Map<String, Api> classes, Map<String, Api> compiled) throws IOException {
        Map<String, Set<String>> problems = new TreeMap<>();
        for (String wanted : BY_NAME) {
            String[] parts = wanted.split(" ");
            Api api = classes.get(parts[0]);
            if (api == null || parts.length > 1 && api.members.keySet().stream().noneMatch(member -> member.startsWith(parts[1]))) {
                problems.put(wanted, new TreeSet<>(Set.of("a lookup by name")));
            }
        }
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(mod))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (entry.getName().endsWith(".class")) {
                    new ClassReader(zip.readAllBytes()).accept(new Uses(classes, compiled, problems,
                            entry.getName().replaceAll(".*/|\\.class$", "")), 0);
                }
            }
        }
        return problems;
    }

    private static boolean isChecked(String name) {
        return CHECKED.stream().anyMatch(name::startsWith);
    }

    /** Collects what one of the mod's classes uses that isn't there. */
    private static final class Uses extends ClassVisitor {
        private final Map<String, Api> classes;
        private final Map<String, Api> compiled;
        private final Map<String, Set<String>> problems;
        private final String self;
        private int line;

        private Uses(Map<String, Api> classes, Map<String, Api> compiled, Map<String, Set<String>> problems, String self) {
            super(Opcodes.ASM9);
            this.classes = classes;
            this.compiled = compiled;
            this.problems = problems;
            this.self = self;
        }

        private void problem(String what) {
            problems.computeIfAbsent(what, key -> new TreeSet<>()).add(line == 0 ? self : self + ":" + line);
        }

        private void type(Type type) {
            Type element = type.getSort() == Type.ARRAY ? type.getElementType() : type;
            if (element.getSort() == Type.METHOD) {
                descriptor(element.getDescriptor());
            } else if (element.getSort() == Type.OBJECT && isChecked(element.getInternalName())
                    && !classes.containsKey(element.getInternalName())) {
                problem(element.getInternalName());
            }
        }

        private void descriptor(String descriptor) {
            for (Type argument : Type.getArgumentTypes(descriptor)) {
                type(argument);
            }
            type(Type.getReturnType(descriptor));
        }

        private void member(String owner, String member, boolean isStatic) {
            if (!isChecked(owner)) {
                return;
            }
            if (!classes.containsKey(owner)) {
                problem(owner);
                return;
            }
            int access = find(classes, owner, member);
            // It can't come from Minecraft if GregTech has it in the version the mod is compiled against.
            if (access == MISSING || access == OUTSIDE && find(compiled, owner, member) >= 0) {
                problem(owner + " " + member);
            } else if (access != OUTSIDE && ((access & Opcodes.ACC_STATIC) != 0) != isStatic) {
                problem(owner + " " + member + (isStatic ? " is no longer static" : " is static"));
            } else if (access != OUTSIDE && (access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED)) == 0) {
                problem(owner + " " + member + " is not accessible");
            }
        }

        private static final int MISSING = -1;
        /** May be inherited from Minecraft or Forge, which are the same for every GregTech version. */
        private static final int OUTSIDE = -2;

        private static int find(Map<String, Api> classes, String owner, String member) {
            Api api = classes.get(owner);
            if (api == null) {
                return owner.equals("java/lang/Object") ? MISSING : OUTSIDE;
            }
            Integer access = api.members.get(member);
            if (access != null) {
                return access;
            }
            int result = MISSING;
            for (String parent : api.parents) {
                int inherited = find(classes, parent, member);
                if (inherited >= 0) {
                    return inherited;
                }
                result = Math.min(result, inherited);
            }
            return result;
        }

        @Override
        public void visit(int version, int access, String name, String signature, String parent, String[] interfaces) {
            type(Type.getObjectType(parent));
            for (String type : interfaces) {
                type(Type.getObjectType(type));
            }
        }

        @Override
        public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
            type(Type.getType(descriptor));
            return null;
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
            line = 0;
            descriptor(descriptor);
            return new MethodVisitor(Opcodes.ASM9) {
                @Override
                public void visitLineNumber(int number, Label start) {
                    line = number;
                }

                @Override
                public void visitTypeInsn(int opcode, String type) {
                    type(Type.getObjectType(type));
                }

                @Override
                public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
                    member(owner, name + ":" + descriptor, opcode == Opcodes.GETSTATIC || opcode == Opcodes.PUTSTATIC);
                }

                @Override
                public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
                    member(owner, name + descriptor, opcode == Opcodes.INVOKESTATIC);
                }

                @Override
                public void visitLdcInsn(Object value) {
                    if (value instanceof Type type) {
                        type(type);
                    }
                }

                @Override
                public void visitInvokeDynamicInsn(String name, String descriptor, Handle bootstrap, Object... arguments) {
                    for (Object argument : arguments) {
                        if (argument instanceof Handle handle) {
                            boolean field = handle.getTag() <= Opcodes.H_PUTSTATIC;
                            member(handle.getOwner(), handle.getName() + (field ? ":" : "") + handle.getDesc(),
                                    handle.getTag() == Opcodes.H_INVOKESTATIC || handle.getTag() == Opcodes.H_GETSTATIC);
                        } else if (argument instanceof Type type) {
                            type(type);
                        }
                    }
                }
            };
        }
    }
}
