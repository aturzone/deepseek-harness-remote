import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import jdk.internal.org.objectweb.asm.*;
import static jdk.internal.org.objectweb.asm.Opcodes.*;

/**
 * Runs the real BloodView on a plain JVM. android.jar holds only empty stubs that throw, so each class of it is written
 * again while it is loaded: a method gives back 0 or null, unless sim/Hooks.java has one named Class_method for it. In
 * the classes of Blood only the native methods, the clock and the timed wait are replaced, by the same rule.
 *
 *   java --add-exports java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED -cp OUT Weave ANDROID.JAR CLASSES MAIN ARGS...
 */
public final class Weave extends ClassLoader {
    private final ZipFile android;
    private final Path classes;
    private final Set<String> hooks = new HashSet<>();
    private final Map<String, String> supers = new HashMap<>();

    private Weave(ZipFile android, Path classes) throws IOException {
        super(Weave.class.getClassLoader());
        this.android = android;
        this.classes = classes;
        new ClassReader(Files.readAllBytes(classes.resolve("sim/Hooks.class"))).accept(new ClassVisitor(ASM8) {
            @Override public MethodVisitor visitMethod(int a, String n, String d, String s, String[] e) { hooks.add(n + d); return null; }
        }, 0);
    }

    public static void main(String[] args) throws Throwable {
        Weave loader = new Weave(new ZipFile(args[0]), Path.of(args[1]));
        Thread.currentThread().setContextClassLoader(loader);
        try {
            loader.loadClass(args[2]).getMethod("main", String[].class).invoke(null, (Object) Arrays.copyOfRange(args, 3, args.length));
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private byte[] bytes(String path) throws IOException {
        if (path.startsWith("android/") || path.startsWith("com/android/")) {
            ZipEntry entry = android.getEntry(path + ".class");
            return entry == null ? null : android.getInputStream(entry).readAllBytes();
        }
        Path file = classes.resolve(path + ".class");
        return Files.exists(file) ? Files.readAllBytes(file) : null;
    }

    @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            Class<?> done = findLoadedClass(name);
            if (done != null) return done;
            String path = name.replace('.', '/');
            if (!path.startsWith("android/") && !path.startsWith("sim/") && !path.startsWith("org/bloodlang/")) return super.loadClass(name, resolve);
            try {
                byte[] data = bytes(path);
                if (data == null) throw new ClassNotFoundException(name);
                if (!path.startsWith("sim/")) data = path.startsWith("android/") ? empty(data) : blood(data);
                return defineClass(name, data, 0, data.length);
            } catch (IOException e) {
                throw new ClassNotFoundException(name, e);
            }
        }
    }

    private ClassWriter writer() {
        return new ClassWriter(ClassWriter.COMPUTE_MAXS);
    }

    private static String simple(String owner) { return owner.substring(owner.lastIndexOf('/') + 1).replace('$', '_'); }

    private static String hooked(int access, String owner, String desc) {
        return (access & ACC_STATIC) != 0 ? desc : "(L" + owner + ";" + desc.substring(1);
    }

    /** Hands the call to its hook, or gives back nothing. */
    private void body(MethodVisitor m, int access, String owner, String name, String desc) {
        String hook = simple(owner) + "_" + (name.equals("<init>") ? "init" : name), wanted = hooked(access, owner, desc);
        boolean has = hooks.contains(hook + wanted);
        if (has) {
            int at = 0;
            for (Type t : Type.getArgumentTypes(wanted)) { m.visitVarInsn(t.getOpcode(ILOAD), at); at += t.getSize(); }
            m.visitMethodInsn(INVOKESTATIC, "sim/Hooks", hook, wanted, false);
        }
        Type back = Type.getReturnType(desc);
        if (!has) zero(m, back);
        m.visitInsn(back.getOpcode(IRETURN));
    }

    private static void zero(MethodVisitor m, Type t) {
        switch (t.getSort()) {
            case Type.VOID -> { }
            case Type.LONG -> m.visitInsn(LCONST_0);
            case Type.FLOAT -> m.visitInsn(FCONST_0);
            case Type.DOUBLE -> m.visitInsn(DCONST_0);
            case Type.OBJECT, Type.ARRAY -> m.visitInsn(ACONST_NULL);
            default -> m.visitInsn(ICONST_0);
        }
    }

    /** The constructor of `owner` that a class below it calls. */
    private String construct(String owner) throws IOException {
        String known = supers.get(owner);
        if (known != null) return known;
        byte[] data = bytes(owner);
        if (data == null) return "()V";
        String[] best = new String[1];
        new ClassReader(data).accept(new ClassVisitor(ASM8) {
            @Override public MethodVisitor visitMethod(int a, String n, String d, String s, String[] e) {
                if (n.equals("<init>") && (best[0] == null || d.length() < best[0].length())) best[0] = d;
                return null;
            }
        }, 0);
        supers.put(owner, best[0]);
        return best[0];
    }

    private byte[] empty(byte[] data) {
        ClassReader from = new ClassReader(data);
        ClassWriter to = writer();
        String self = from.getClassName(), above = from.getSuperName();
        boolean contract = (from.getAccess() & ACC_INTERFACE) != 0;
        from.accept(new ClassVisitor(ASM8, to) {
            @Override public void visit(int v, int a, String n, String s, String up, String[] in) {
                super.visit(V11, contract ? a : a & ~(ACC_FINAL | ACC_ABSTRACT), n, s, up, in);
            }
            @Override public FieldVisitor visitField(int a, String n, String d, String s, Object v) {
                return super.visitField(contract ? a : a & ~ACC_FINAL, n, d, s, v);
            }
            @Override public MethodVisitor visitMethod(int a, String n, String d, String s, String[] e) {
                if (n.equals("<clinit>")) return null;
                if (contract && (a & ACC_ABSTRACT) != 0) return super.visitMethod(a, n, d, s, e);
                int access = a & ~(ACC_NATIVE | ACC_ABSTRACT | ACC_FINAL);
                if (n.equals("<init>")) access = access & ~(ACC_PRIVATE | ACC_PROTECTED) | ACC_PUBLIC;
                MethodVisitor m = super.visitMethod(access, n, d, s, e);
                m.visitCode();
                if (n.equals("<init>")) {
                    String up;
                    try { up = construct(above); } catch (IOException x) { throw new UncheckedIOException(x); }
                    m.visitVarInsn(ALOAD, 0);
                    for (Type t : Type.getArgumentTypes(up)) zero(m, t);
                    m.visitMethodInsn(INVOKESPECIAL, above, "<init>", up, false);
                }
                body(m, a, self, n, d);
                m.visitMaxs(0, 0);
                m.visitEnd();
                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES);
        return to.toByteArray();
    }

    private byte[] blood(byte[] data) {
        ClassReader from = new ClassReader(data);
        ClassWriter to = writer();
        String self = from.getClassName();
        from.accept(new ClassVisitor(ASM8, to) {
            @Override public MethodVisitor visitMethod(int a, String n, String d, String s, String[] e) {
                MethodVisitor m = super.visitMethod(a & ~ACC_NATIVE, n, d, s, e);
                if ((a & ACC_NATIVE) != 0) {
                    m.visitCode();
                    body(m, a, self, n, d);
                    m.visitMaxs(0, 0);
                    m.visitEnd();
                    return null;
                }
                return new MethodVisitor(ASM8, m) {
                    @Override public void visitMethodInsn(int op, String owner, String name, String desc, boolean face) {
                        if (owner.equals("java/lang/System") && name.equals("nanoTime")) super.visitMethodInsn(INVOKESTATIC, "sim/Hooks", "nanoTime", desc, false);
                        else if (owner.equals("java/util/concurrent/CountDownLatch") && name.equals("await") && desc.startsWith("(J"))
                            super.visitMethodInsn(INVOKESTATIC, "sim/Hooks", "await", "(Ljava/util/concurrent/CountDownLatch;" + desc.substring(1), false);
                        else super.visitMethodInsn(op, owner, name, desc, face);
                    }
                };
            }
        }, 0);
        return to.toByteArray();
    }
}

/** A copy of android.jar to compile against, with nothing abstract, hidden or final in its classes. */
final class Open {
    public static void main(String[] args) throws IOException {
        try (ZipFile in = new ZipFile(args[0]); ZipOutputStream out = new ZipOutputStream(new FileOutputStream(args[1]))) {
            for (ZipEntry entry : Collections.list(in.entries())) {
                if (!entry.getName().startsWith("android/") || !entry.getName().endsWith(".class")) continue;
                ClassWriter to = new ClassWriter(0);
                ClassReader from = new ClassReader(in.getInputStream(entry));
                boolean contract = (from.getAccess() & ACC_INTERFACE) != 0;
                from.accept(new ClassVisitor(ASM8, to) {
                    @Override public void visit(int v, int a, String n, String s, String up, String[] i) {
                        super.visit(v, contract ? a : a & ~ACC_ABSTRACT, n, s, up, i);
                    }
                    @Override public MethodVisitor visitMethod(int a, String n, String d, String s, String[] e) {
                        if (n.equals("<init>")) a = a & ~(ACC_PRIVATE | ACC_PROTECTED) | ACC_PUBLIC;
                        return super.visitMethod(contract ? a : a & ~ACC_ABSTRACT, n, d, s, e);
                    }
                }, ClassReader.SKIP_CODE);
                out.putNextEntry(new ZipEntry(entry.getName()));
                out.write(to.toByteArray());
            }
        }
    }
}
