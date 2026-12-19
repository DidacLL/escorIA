package escoria.dashboard;

/** Display-only Java class names. Wire values and saved source stay qualified. */
final class ClassNames {

    private ClassNames() {}

    static String display(String qualified) {
        if (qualified == null) {
            return "";
        }
        // Binary nested names use '$'; canonical nested names retain the outer type.
        String name = qualified.replace('$', '.');
        String[] parts = name.split("\\.");
        for (int i = 0, start = 0; i < parts.length; start += parts[i++].length() + 1) {
            if (!parts[i].isEmpty() && Character.isUpperCase(parts[i].charAt(0))) {
                return name.substring(start);
            }
        }
        return name.substring(name.lastIndexOf('.') + 1);
    }
}
