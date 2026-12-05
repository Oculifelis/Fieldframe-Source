package dev.fieldframe.core.material;

import dev.fieldframe.api.data.FfData;
import dev.fieldframe.api.data.FfJson;
import dev.fieldframe.api.process.MachineData;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Which mod's item the Tag Unifier turns common-tag items into: the first namespace in this list that has an item in
 * the tag wins. Default: Metallurgy, then vanilla, then Fieldframe.
 * <p>
 * Datapacks set it in {@code data/<ns>/fieldframe/unification/*.json}, applied in file-id order:
 * <pre>
 * { "replace": true, "prefer": ["metallurgy", "minecraft", "fieldframe"] }   (the shipped default.json)
 * { "prefer": ["create"] }        puts Create first, the rest keep their order
 * { "avoid": ["minecraft"] }      drops vanilla from the list
 * </pre>
 * {@code prefer} lists most preferred first. {@code replace} starts from an empty list. Java and KubeJS contributors
 * ({@link MachineData#addUnificationContributor}) can put other mods first; a Tag Unifier's own "preferred" setting
 * overrides the list for that module. Recomputed after every data reload.
 */
public final class Unification {
    public static final List<String> DEFAULT = List.of("metallurgy", "minecraft", "fieldframe");

    private static volatile List<String> preferred;
    private static volatile List<String> fromData = DEFAULT;

    private Unification() {
    }

    static final class Sink implements MachineData.UnificationSink {
        final List<String> list;

        Sink(List<String> base) {
            list = new ArrayList<>(base);
        }

        void preferAll(List<String> namespaces) {
            for (int i = namespaces.size() - 1; i >= 0; i--) {
                prefer(namespaces.get(i));
            }
        }

        @Override
        public void prefer(String namespace) {
            String ns = clean(namespace);
            list.remove(ns);
            list.add(0, ns);
        }

        @Override
        public void avoid(String namespace) {
            list.remove(clean(namespace));
        }

        private static String clean(String ns) {
            String s = ns == null ? "" : ns.trim().toLowerCase(Locale.ROOT);
            if (!s.matches("[a-z0-9_.-]+")) {
                throw new IllegalArgumentException("bad namespace '" + ns + "'");
            }
            return s;
        }
    }

    /** The preferred namespaces, most preferred first. */
    public static List<String> preferred() {
        List<String> p = preferred;
        if (p == null) {
            Sink sink = new Sink(fromData);
            for (Consumer<MachineData.UnificationSink> c : MachineData.unificationContributors()) {
                try {
                    c.accept(sink);
                } catch (RuntimeException ignored) {
                    // A broken script entry leaves the list as it was.
                }
            }
            p = List.copyOf(sink.list);
            preferred = p;
        }
        return p;
    }

    /** Loads the datapack files (id to JSON text); returns one error per bad file, which is skipped. */
    public static List<String> load(Map<String, String> files) {
        Sink sink = new Sink(DEFAULT);
        List<String> errors = new ArrayList<>();
        new TreeMap<>(files).forEach((id, json) -> {
            try {
                FfData d = FfJson.parse(json);
                Sink staged = new Sink(d.getBool("replace", false) ? List.of() : sink.list);
                staged.preferAll(strings(d, "prefer"));
                for (String ns : strings(d, "avoid")) {
                    staged.avoid(ns);
                }
                sink.list.clear();
                sink.list.addAll(staged.list);
            } catch (RuntimeException e) {
                errors.add(id + ": " + e.getMessage());
            }
        });
        fromData = List.copyOf(sink.list);
        invalidate();
        return errors;
    }

    /** The list from datapacks alone, before Java and KubeJS contributors. */
    public static List<String> fromData() {
        return fromData;
    }

    /** Back to the built-in default with no datapack files (tests). */
    public static void resetData() {
        fromData = DEFAULT;
        invalidate();
    }

    private static List<String> strings(FfData d, String key) {
        List<String> out = new ArrayList<>();
        if (d.has(key)) {
            for (Object o : d.getList(key)) {
                if (!(o instanceof String s)) {
                    throw new IllegalArgumentException("'" + key + "' must be a list of namespaces");
                }
                out.add(s);
            }
        }
        return out;
    }

    /** Data was reloaded: contributors run again on next use. */
    public static void invalidate() {
        preferred = null;
    }
}
