package com.esde.artgrabber;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Emulators ES-DE doesn't know yet (new ones, forks, test builds), added as extra launch options to ES-DE's own systems.
 *
 * Each one is a command in the system's copied definition (see PortSystems) that names the app directly,
 * %ANDROIDAPP%=package/activity, followed by how the game is handed over (%ACTION%, %DATA%, %EXTRA_...). That form needs
 * no find rule in es_find_rules.xml. ES-DE then offers it like any other emulator: as the system's emulator (Other
 * settings → Alternative emulators) or per game. No Android code: tested on the desktop.
 */
final class CustomEmulators {
    private CustomEmulators() { }

    static class Emu {
        String label = "", pkg = "", activity = "", launch = "", extensions = "";
        boolean clearTask;
        final Set<String> systems = new LinkedHashSet<String>();
        /** Systems where it was made the emulator ES-DE uses (the gamelist's alternativeEmulator). */
        final Set<String> defaults = new LinkedHashSet<String>();

        String target() { return activity == null || activity.trim().isEmpty() ? pkg.trim() : pkg.trim() + "/" + activity.trim(); }

        /** The command's text, without the <command> tag. */
        String commandBody() {
            StringBuilder b = new StringBuilder("%ANDROIDAPP%=").append(target());
            if (clearTask) b.append(" %ACTIVITY_CLEAR_TASK% %ACTIVITY_CLEAR_TOP%");
            String l = launch == null ? "" : launch.trim();
            if (l.length() > 0) b.append(' ').append(l);
            return b.toString();
        }

        String commandXml() { return "<command label=\"" + EsdeConfig.x(label.trim()) + "\">" + EsdeConfig.x(commandBody()) + "</command>"; }

        Emu copy() {
            Emu e = new Emu();
            e.label = label; e.pkg = pkg; e.activity = activity; e.launch = launch; e.extensions = extensions; e.clearTask = clearTask;
            e.systems.addAll(systems); e.defaults.addAll(defaults);
            return e;
        }
    }

    // ================================================================ how the game is handed over

    /** {name, the launch text} – what most Android emulators take. */
    static final String[][] WAYS = {
            {"Game file as a content URI (newer emulators: %ROMPROVIDER%)", "%ACTION%=android.intent.action.VIEW %DATA%=%ROMPROVIDER%"},
            {"Game file as a storage URI (most older emulators: %ROMSAF%)", "%ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%"},
            {"Game file path in an extra (%EXTRA_name%=%ROM%)", "%EXTRA_" + "ROM" + "%=%ROM%"},
            {"Nothing: just open the app", ""},
    };

    /** Emulators whose way of starting a game is known, filled in when you pick that app. */
    static final List<Emu> PRESETS = new ArrayList<Emu>();
    static {
        // https://github.com/JoeysRetroHandhelds/joey64 README, "Starting games from a frontend"
        Emu j = new Emu();
        j.label = "Joey64 (Standalone)";
        j.pkg = "com.joeysretro.joey64";
        j.activity = "com.joeysretro.joey64.MainActivity";
        j.launch = WAYS[0][1];
        j.systems.addAll(Arrays.asList("n64", "n64dd"));
        PRESETS.add(j);
    }

    static Emu preset(String pkg) {
        for (Emu p : PRESETS) if (p.pkg.equals(pkg)) return p.copy();
        return null;
    }

    /**
     * The launch options of ES-DE's standalone emulators in these systems, as {label, what follows the app}: for a fork
     * or a new build of a known emulator, which takes games the same way.
     */
    static List<String[]> knownWays(List<PortSystems.Sys> systems) {
        List<String[]> out = new ArrayList<String[]>();
        Set<String> seen = new LinkedHashSet<String>();
        Matcher m;
        for (PortSystems.Sys s : systems) {
            m = Pattern.compile("<command label=\"([^\"]*)\">([^<]*)</command>").matcher(s.block);
            while (m.find()) {
                String body = EsdeConfig.unx(m.group(2)).trim();
                if (!body.startsWith("%EMULATOR_") || body.startsWith("%EMULATOR_RETROARCH%")) continue;
                String rest = body.replaceFirst("^%EMULATOR_[^%]*%\\s*", "").trim();
                if (seen.add(EsdeConfig.unx(m.group(1)) + "\n" + rest)) out.add(new String[]{EsdeConfig.unx(m.group(1)), rest});
            }
        }
        return out;
    }

    // ================================================================ checks

    static final Pattern PACKAGE = Pattern.compile("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+");

    /** What's wrong with it, or null. labelsInUse: every other launch option's label in its systems, lower-case. */
    static String problem(Emu e, Set<String> labelsInUse) {
        String l = e.label == null ? "" : e.label.trim();
        if (l.isEmpty()) return "Give it a name.";
        if (l.contains("\"") || l.contains("<") || l.contains(">")) return "The name can't contain \" < or >.";
        if (labelsInUse.contains(l.toLowerCase(Locale.ROOT))) return "\"" + l + "\" is already an emulator's name in one of those systems. Choose another.";
        if (!PACKAGE.matcher(e.pkg.trim()).matches()) return "Choose the emulator's app.";
        if (e.activity != null && e.activity.trim().length() > 0 && !e.activity.trim().matches("[A-Za-z0-9_.$]+"))
            return "That activity name isn't valid.";
        if (e.systems.isEmpty()) return "Choose at least one system.";
        String launch = e.launch == null ? "" : e.launch;
        if (launch.contains("%ANDROIDAPP%") || launch.contains("%EMULATOR_")) return "The launch settings name the app already: leave out %ANDROIDAPP% and %EMULATOR_...%.";
        if (launch.contains("<") || launch.contains(">")) return "The launch settings can't contain < or >.";
        if (countQuotes(launch) % 2 != 0) return "The launch settings have an unclosed quote.";
        for (String x : splitExts(e.extensions)) if (!x.matches("\\.[A-Za-z0-9_+-]{1,12}")) return "\"" + x + "\" isn't a file type (like .z64).";
        return null;
    }

    private static int countQuotes(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == '"' && (i == 0 || s.charAt(i - 1) != '\\')) n++;
        return n;
    }

    /** ".z64, z64 .N64" -> [.z64, .N64] */
    static List<String> splitExts(String s) {
        List<String> out = new ArrayList<String>();
        if (s == null) return out;
        for (String p : s.split("[\\s,;]+")) {
            p = p.trim();
            if (p.isEmpty()) continue;
            out.add(p.startsWith(".") ? p : "." + p);
        }
        return out;
    }

    /** Both cases of every extension, as ES-DE lists them. */
    static List<String> bothCases(String s) {
        Set<String> out = new LinkedHashSet<String>();
        for (String x : splitExts(s)) { out.add(x.toLowerCase(Locale.ROOT)); out.add(x.toUpperCase(Locale.ROOT)); }
        return new ArrayList<String>(out);
    }

    // ================================================================ registry (ES-DE/commander/emulators.json)

    static List<Emu> parse(String json) {
        List<Emu> out = new ArrayList<Emu>();
        if (json == null || json.trim().isEmpty()) return out;
        try {
            JSONArray arr = new JSONObject(json).optJSONArray("emulators");
            if (arr == null) return out;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Emu e = new Emu();
                e.label = o.optString("label");
                e.pkg = o.optString("package");
                e.activity = o.optString("activity");
                e.launch = o.optString("launch");
                e.extensions = o.optString("extensions");
                e.clearTask = o.optBoolean("clearTask");
                JSONArray s = o.optJSONArray("systems");
                if (s != null) for (int k = 0; k < s.length(); k++) e.systems.add(s.getString(k));
                JSONArray d = o.optJSONArray("defaults");
                if (d != null) for (int k = 0; k < d.length(); k++) e.defaults.add(d.getString(k));
                out.add(e);
            }
        } catch (JSONException ignored) { }
        return out;
    }

    static String toJson(List<Emu> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Emu e : list) {
                JSONObject o = new JSONObject().put("label", e.label.trim()).put("package", e.pkg.trim())
                        .put("activity", e.activity == null ? "" : e.activity.trim()).put("launch", e.launch == null ? "" : e.launch.trim())
                        .put("extensions", e.extensions == null ? "" : e.extensions.trim()).put("clearTask", e.clearTask);
                o.put("systems", new JSONArray(new ArrayList<String>(e.systems)));
                o.put("defaults", new JSONArray(new ArrayList<String>(e.defaults)));
                arr.put(o);
            }
            return new JSONObject().put("note", "Emulators added by ES-DE Commander. Edit them in the app.").put("emulators", arr).toString(2) + "\n";
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    // ================================================================ gamelist.xml: the system's emulator, and per-game choices

    private static final Pattern SYS_EMU = Pattern.compile("(?s)[ \\t]*<alternativeEmulator>.*?</alternativeEmulator>[ \\t]*\\r?\\n?");
    private static final Pattern SYS_LABEL = Pattern.compile("(?s)<alternativeEmulator>.*?<label>(.*?)</label>");

    /** The emulator the system uses, if one is chosen in ES-DE (else ES-DE's first). */
    static String systemEmulator(String gamelist) {
        if (gamelist == null) return null;
        Matcher m = SYS_LABEL.matcher(gamelist);
        return m.find() ? EsdeConfig.unx(m.group(1).trim()) : null;
    }

    /** Makes this the system's emulator, where ES-DE itself writes it (before <gameList>). */
    static String setSystemEmulator(String gamelist, String label) {
        String block = "<alternativeEmulator>\n\t<label>" + EsdeConfig.x(label) + "</label>\n</alternativeEmulator>\n";
        String text = gamelist;
        if (text == null || !text.contains("<gameList")) text = "<?xml version=\"1.0\"?>\n<gameList>\n</gameList>\n";
        Matcher m = SYS_EMU.matcher(text);
        if (m.find()) return text.substring(0, m.start()) + block + text.substring(m.end());
        int g = text.indexOf("<gameList");
        return text.substring(0, g) + block + text.substring(g);
    }

    /** Puts ES-DE's own choice back, if this label is the one chosen. */
    static String clearSystemEmulator(String gamelist, String label) {
        if (gamelist == null || !label.equals(systemEmulator(gamelist))) return gamelist;
        return SYS_EMU.matcher(gamelist).replaceFirst("");
    }

    /** Games set to this emulator in ES-DE: renamed with it (newLabel), or back to the system's (null). */
    static String renameGameEmulator(String gamelist, String oldLabel, String newLabel) {
        if (gamelist == null) return null;
        Pattern p = Pattern.compile("[ \\t]*<altemulator>\\s*" + Pattern.quote(EsdeConfig.x(oldLabel)) + "\\s*</altemulator>[ \\t]*\\r?\\n?");
        Matcher m = p.matcher(gamelist);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String rep = "";
            if (newLabel != null) rep = m.group().replace(EsdeConfig.x(oldLabel), EsdeConfig.x(newLabel));
            m.appendReplacement(b, Matcher.quoteReplacement(rep));
        }
        m.appendTail(b);
        return b.toString();
    }
}
