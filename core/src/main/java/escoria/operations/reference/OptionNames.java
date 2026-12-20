package escoria.operations.reference;

import escoria.families.OptionResolve;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

final class OptionNames {

    private OptionNames() {}

    static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return Normalizer.normalize(value.strip(), Normalizer.Form.NFC)
            .toLowerCase(Locale.ROOT).replaceAll("\\h+", " ");
    }

    static List<String> names(OptionResolve.Option option) {
        var names = new ArrayList<String>();
        names.add(normalize(option.name()));
        if (option.aliases() != null) {
            for (String alias : option.aliases()) {
                names.add(normalize(alias));
            }
        }
        return names;
    }

    static OptionResolve.Result resolve(LinkedHashSet<String> ids) {
        if (ids.isEmpty()) {
            return new OptionResolve.Result(OptionResolve.Status.UNRESOLVED, null, List.of());
        }
        if (ids.size() == 1) {
            return new OptionResolve.Result(OptionResolve.Status.SELECTED, ids.getFirst(), List.of());
        }
        return new OptionResolve.Result(OptionResolve.Status.AMBIGUOUS, null, List.copyOf(ids));
    }
}
