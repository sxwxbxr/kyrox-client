import java.io.DataInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/** Run with Java 8: every class of the jar is version 52 at most and names nothing of the JDK that Java 8 lacks. */
public class CheckJar {
    private static final List<String> problems = new ArrayList<>();
    private static final Set<String> entries = new HashSet<>();
    /** Every class of the shaded Java stand-ins that another class names. */
    private static final Set<String> shaded = new TreeSet<>();

    public static void main(String[] args) throws Exception {
        if (!System.getProperty("java.specification.version").equals("1.8")) throw new IllegalStateException("needs Java 8");
        int classes = 0;
        try (JarFile jar = new JarFile(args[0])) {
            for (JarEntry e : Collections.list(jar.entries())) {
                entries.add(e.getName());
                if (e.getName().startsWith("META-INF/versions/")) problems.add("multi release entry " + e.getName());
                if (e.getName().contains("SelfTest") || e.getName().contains("hiddenwindow") || e.getName().contains("junit"))
                    problems.add("test code " + e.getName());
                if (!e.getName().endsWith(".class")) continue;
                classes++;
                try (DataInputStream in = new DataInputStream(jar.getInputStream(e))) {
                    check(e.getName(), in);
                }
            }
        }
        for (String name : shaded) if (!entries.contains(name + ".class")) problems.add("shaded class missing: " + name);
        problems.forEach(System.out::println);
        System.out.println(classes + " classes, " + problems.size() + " problems");
        System.exit(problems.isEmpty() ? 0 : 1);
    }

    private static void check(String name, DataInputStream in) throws Exception {
        in.readInt();
        in.readUnsignedShort();
        int major = in.readUnsignedShort();
        if (major > 52) problems.add(name + " has class version " + major);
        int n = in.readUnsignedShort();
        Object[] pool = new Object[n];
        int[] tags = new int[n];
        for (int i = 1; i < n; i++) {
            int tag = tags[i] = in.readUnsignedByte();
            switch (tag) {
                case 1: pool[i] = in.readUTF(); break;
                case 7: case 8: case 16: case 19: case 20: pool[i] = in.readUnsignedShort(); break;
                case 9: case 10: case 11: case 12: case 17: case 18: pool[i] = new int[] {in.readUnsignedShort(), in.readUnsignedShort()}; break;
                case 3: case 4: in.readInt(); break;
                case 5: case 6: in.readLong(); i++; break;
                case 15: in.readUnsignedByte(); in.readUnsignedShort(); break;
                default: throw new IllegalStateException("tag " + tag);
            }
        }
        for (int i = 1; i < n; i++) {
            if (tags[i] == 7) {
                String type = (String) pool[(Integer) pool[i]];
                if (type.contains("/jvmdg/") && type.charAt(0) != '[') shaded.add(type);
                find(name, type);
            } else if (tags[i] >= 9 && tags[i] <= 11) {
                int[] ref = (int[]) pool[i], nt = (int[]) pool[ref[1]];
                String owner = (String) pool[(Integer) pool[ref[0]]];
                Class<?> c = find(name, owner);
                String member = (String) pool[nt[0]], type = (String) pool[nt[1]];
                if (c != null && !has(c, member, type)) problems.add(name + " uses missing " + owner + "." + member + type);
            }
        }
    }

    /** @return the class of the JDK, or null for foreign classes and arrays */
    private static Class<?> find(String where, String type) {
        if (type.startsWith("[") || !(type.startsWith("java/") || type.startsWith("javax/"))) return null;
        try {
            return Class.forName(type.replace('/', '.'), false, ClassLoader.getSystemClassLoader());
        } catch (ClassNotFoundException e) {
            problems.add(where + " uses missing " + type);
            return null;
        }
    }

    private static boolean has(Class<?> c, String member, String type) {
        if (c == null) return false;
        if (type.charAt(0) != '(') {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) if (f.getName().equals(member) && descriptor(f.getType()).equals(type)) return true;
        } else if (member.equals("<init>")) {
            for (java.lang.reflect.Constructor<?> m : c.getDeclaredConstructors()) if (("(" + descriptors(m.getParameterTypes()) + ")V").equals(type)) return true;
            return false;
        } else {
            for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                if (!m.getName().equals(member)) continue;
                // MethodHandle and friends accept any signature.
                if (c.getName().startsWith("java.lang.invoke.") && m.isVarArgs()) return true;
                if (("(" + descriptors(m.getParameterTypes()) + ")" + descriptor(m.getReturnType())).equals(type)) return true;
            }
        }
        if (has(c.getSuperclass(), member, type)) return true;
        if (c.isInterface() && has(Object.class, member, type)) return true;
        for (Class<?> i : c.getInterfaces()) if (has(i, member, type)) return true;
        return false;
    }

    private static String descriptors(Class<?>[] types) {
        StringBuilder out = new StringBuilder();
        for (Class<?> t : types) out.append(descriptor(t));
        return out.toString();
    }

    private static String descriptor(Class<?> t) {
        String array = java.lang.reflect.Array.newInstance(t == void.class ? int.class : t, 0).getClass().getName().replace('.', '/');
        return t == void.class ? "V" : array.substring(1);
    }
}
