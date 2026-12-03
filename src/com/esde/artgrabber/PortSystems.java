package com.esde.artgrabber;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Android ports inside one of ES-DE's own systems (an Android Dragon Quest in PlayStation 2, say).
 *
 * ES-DE lists only a system's own file types and starts every game with that system's emulator, so the app puts a
 * copy of ES-DE's definition of the system in the custom systems file, with two additions: .app files, and an
 * "Android port" launch option that opens the app the same way ES-DE's Android Apps system does. Each port is then
 * set to use that option in the system's gamelist (ES-DE's per-game "alternative emulator"). Everything else in the
 * definition, including the order of its emulators, stays exactly as ES-DE has it.
 *
 * No Android code: tested on the desktop with ES-DE's real bundled file.
 */
final class PortSystems {
    private PortSystems() { }

    /** The launch option ports use; also what each port's gamelist entry names. */
    static final String LABEL = "Android port";
    static final String COMMAND = "<command label=\"" + LABEL + "\">%ANDROIDAPP%=%FILEINJECT%</command>";

    /** Systems that already are Android apps: ports go into the console systems, not these. */
    static final Set<String> NOT_OFFERED = new HashSet<String>(Arrays.asList("androidapps", "androidgames", "emulators", "android"));

    static class Sys {
        final String name, fullName, block;
        Sys(String name, String fullName, String block) { this.name = name; this.fullName = fullName; this.block = block; }
        @Override public String toString() { return fullName; }
    }

    private static final Pattern SYSTEM = Pattern.compile("(?s)<system>.*?</system>");
    private static final Pattern NAME = Pattern.compile("<name>\\s*([^<]*?)\\s*</name>");
    private static final Pattern FULLNAME = Pattern.compile("<fullname>\\s*([^<]*?)\\s*</fullname>");

    /** Every system in an es_systems.xml, in file order. */
    static List<Sys> parse(String xml) {
        List<Sys> out = new ArrayList<Sys>();
        if (xml == null) return out;
        Matcher m = SYSTEM.matcher(xml);
        while (m.find()) {
            String b = m.group();
            Matcher n = NAME.matcher(b), f = FULLNAME.matcher(b);
            if (!n.find()) continue;
            String name = n.group(1);
            out.add(new Sys(name, f.find() ? EsdeConfig.unx(f.group(1)) : name, b));
        }
        return out;
    }

    static Sys find(String xml, String name) {
        for (Sys s : parse(xml)) if (s.name.equalsIgnoreCase(name)) return s;
        return null;
    }

    /** The systems ports can go into. */
    static List<Sys> offered(String xml) {
        List<Sys> out = new ArrayList<Sys>();
        for (Sys s : parse(xml)) if (!NOT_OFFERED.contains(s.name.toLowerCase(java.util.Locale.ROOT))) out.add(s);
        return out;
    }

    /** ES-DE's definition with .app files and the Android port launch option added (indented like the custom file). */
    static String override(Sys s) { return override(s, true, java.util.Collections.<CustomEmulators.Emu>emptyList()); }

    /**
     * ES-DE's definition plus what this app adds: Android ports (.app files and the Android port option) and added
     * emulators (their launch options after ES-DE's own, and any extra file types they take). ES-DE's own emulators
     * stay first and in their order.
     */
    static String override(Sys s, boolean ports, List<CustomEmulators.Emu> emus) {
        String b = s.block;
        List<String> addExt = new ArrayList<String>();
        if (ports) addExt.addAll(Arrays.asList(".app", ".APP"));
        for (CustomEmulators.Emu e : emus) addExt.addAll(CustomEmulators.bothCases(e.extensions));
        Matcher ext = Pattern.compile("(?s)(<extension>)(.*?)(</extension>)").matcher(b);
        if (ext.find()) {
            String list = ext.group(2).trim();
            for (String x : addExt) if (!(" " + list + " ").contains(" " + x + " ")) list = list + " " + x;
            b = b.substring(0, ext.start()) + ext.group(1) + list + ext.group(3) + b.substring(ext.end());
        } else if (!addExt.isEmpty()) {
            StringBuilder l = new StringBuilder();
            for (String x : new java.util.LinkedHashSet<String>(addExt)) l.append(l.length() == 0 ? "" : " ").append(x);
            b = b.replaceFirst("</name>", "</name>\n        <extension>" + Matcher.quoteReplacement(l.toString()) + "</extension>");
        }
        StringBuilder add = new StringBuilder();
        List<String> what = new ArrayList<String>();
        if (ports) { if (!b.contains(COMMAND)) add.append("\n        ").append(COMMAND); what.add("Android ports"); }
        for (CustomEmulators.Emu e : emus) { add.append("\n        ").append(e.commandXml()); what.add(e.label.trim()); }
        if (add.length() > 0) {
            int last = b.lastIndexOf("</command>");
            if (last >= 0) b = b.substring(0, last + "</command>".length()) + add + b.substring(last + "</command>".length());
            else if (b.contains("</extension>")) b = b.replaceFirst("</extension>", "</extension>" + Matcher.quoteReplacement(add.toString()));
            else b = b.replaceFirst("</name>", "</name>" + Matcher.quoteReplacement(add.toString()));
        }
        StringBuilder note = new StringBuilder();
        for (String w : what) note.append(note.length() == 0 ? "" : ", ").append(w);
        b = b.replaceFirst("<system>", Matcher.quoteReplacement("<system>\n        <!-- ES-DE's own " + safeComment(s.name)
                + " definition, plus what ES-DE Commander added: " + safeComment(note.toString()) + " -->"));
        // the bundled file indents systems by 4; keep that, so the block lines up in the custom file
        return b.startsWith("    ") ? b : "    " + b;
    }

    static String safeComment(String t) {
        String c = EsdeConfig.x(t);
        while (c.contains("--")) c = c.replace("--", "- -");
        return c;
    }

    /** A short fingerprint of ES-DE's definition, to notice when a newer ES-DE definition comes with an app update. */
    static String fingerprint(Sys s) {
        int h = s.block.replaceAll("\\s+", " ").hashCode();
        return Integer.toHexString(h);
    }

    // ================================================================ gamelist.xml

    private static Pattern gameFor(String file) {
        String p = "(?:\\./)?" + Pattern.quote(EsdeConfig.x(file));
        return Pattern.compile("(?s)[ \\t]*<game>(?:(?!</game>).)*?<path>\\s*" + p + "\\s*</path>.*?</game>[ \\t]*\\r?\\n?");
    }

    /** Sets this file's alternative emulator to the Android port option, adding an entry if it has none. */
    static String setPort(String gamelist, String file, String name) {
        String text = gamelist;
        if (text == null || !text.contains("</gameList>")) text = "<?xml version=\"1.0\"?>\n<gameList>\n</gameList>\n";
        Matcher m = gameFor(file).matcher(text);
        String alt = "<altemulator>" + EsdeConfig.x(LABEL) + "</altemulator>";
        if (m.find()) {
            String g = m.group();
            String ng;
            if (g.contains("<altemulator>")) ng = g.replaceFirst("(?s)<altemulator>.*?</altemulator>", Matcher.quoteReplacement(alt));
            else {
                int end = g.lastIndexOf("</game>");
                ng = g.substring(0, end) + "\t" + alt + "\n\t" + g.substring(end);
            }
            return text.substring(0, m.start()) + ng + text.substring(m.end());
        }
        String entry = "\t<game>\n\t\t<path>./" + EsdeConfig.x(file) + "</path>\n\t\t<name>" + EsdeConfig.x(name)
                + "</name>\n\t\t" + alt + "\n\t</game>\n";
        return EsdeConfig.insertBefore(text, "</gameList>", entry);
    }

    /** Removes this file's entry (used when a port is taken out). */
    static String removeGame(String gamelist, String file) {
        if (gamelist == null) return null;
        return gameFor(file).matcher(gamelist).replaceAll("");
    }

    static boolean isPort(String gamelist, String file) {
        if (gamelist == null) return false;
        Matcher m = gameFor(file).matcher(gamelist);
        return m.find() && m.group().contains("<altemulator>" + EsdeConfig.x(LABEL) + "</altemulator>");
    }
}
