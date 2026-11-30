package com.esde.artgrabber;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A list of every game ES-DE shows, grouped by system, without Android apps and emulators. Titles come from ES-DE's
 * gamelists (what ES-DE shows), falling back to a cleaned-up file name; games hidden in ES-DE are left out.
 * No Android code: tested on the desktop.
 */
final class GameList {

    static class Game {
        final String system, systemName, title, file;
        Game(String system, String systemName, String title, String file) {
            this.system = system; this.systemName = systemName; this.title = title; this.file = file;
        }
    }

    static class Result {
        final List<Game> games = new ArrayList<Game>();
        /** system folder -> its games, in display order */
        final Map<String, List<Game>> bySystem = new LinkedHashMap<String, List<Game>>();
        final List<String> skippedSystems = new ArrayList<String>();   // app and emulator systems left out
        int hidden;
    }

    /** Display names: ES-DE's own definitions, then your custom systems file and categories (later ones win). */
    static Map<String, String> fullNames(String... systemsXml) {
        Map<String, String> out = new HashMap<String, String>();
        for (String xml : systemsXml)
            for (PortSystems.Sys s : PortSystems.parse(xml)) out.put(s.name.toLowerCase(Locale.ROOT), s.fullName);
        return out;
    }

    static Result collect(Engine e, Map<String, String> fullNames) {
        Result r = new Result();
        List<Game> all = new ArrayList<Game>();
        for (String sys : e.systems()) {
            if (e.isAppSystem(sys)) { r.skippedSystems.add(sys); continue; }
            Map<String, String> titles = e.titles(sys);
            Set<String> hidden = hiddenPaths(e, sys);
            String sysName = fullNames.get(sys.toLowerCase(Locale.ROOT));
            if (sysName == null || sysName.isEmpty()) sysName = sys;
            for (Engine.GameFile g : e.scanSystem(sys)) {
                if (hidden.contains(Engine.normPath(g.rel))) { r.hidden++; continue; }
                all.add(new Game(sys, sysName, e.searchName(g, titles), g.rel));
            }
        }
        Collections.sort(all, new Comparator<Game>() {
            public int compare(Game a, Game b) {
                int c = a.systemName.compareToIgnoreCase(b.systemName);
                if (c == 0) c = a.system.compareToIgnoreCase(b.system);
                return c != 0 ? c : sortKey(a.title).compareTo(sortKey(b.title));
            }
        });
        for (Game g : all) {
            r.games.add(g);
            List<Game> l = r.bySystem.get(g.system);
            if (l == null) r.bySystem.put(g.system, l = new ArrayList<Game>());
            l.add(g);
        }
        return r;
    }

    /** Alphabetical, ignoring case and a leading "The ". */
    static String sortKey(String t) {
        String s = t.toLowerCase(Locale.ROOT).trim();
        return s.startsWith("the ") ? s.substring(4) : s;
    }

    private static final Pattern GAME = Pattern.compile("(?s)<game\\b.*?</game>");
    private static final Pattern PATH = Pattern.compile("(?s)<path>(.*?)</path>");
    private static final Pattern HIDDEN = Pattern.compile("<hidden>\\s*true\\s*</hidden>");

    /** Files marked hidden in ES-DE's gamelist (Edit metadata → Hidden). */
    static Set<String> hiddenPaths(Engine e, String system) {
        Set<String> out = new HashSet<String>();
        File[] lists = {e.esdeDir == null ? null : new File(e.esdeDir, "gamelists/" + system + "/gamelist.xml"),
                new File(e.systemDirs.get(system), "gamelist.xml")};
        for (File f : lists) {
            if (f == null) continue;
            String text = EsdeConfig.read(f);
            if (text == null) continue;
            Matcher g = GAME.matcher(text);
            while (g.find()) {
                if (!HIDDEN.matcher(g.group()).find()) continue;
                Matcher p = PATH.matcher(g.group());
                if (!p.find()) continue;
                String pv = EsdeConfig.unx(p.group(1).trim());
                if (pv.startsWith("./")) pv = pv.substring(2);
                out.add(Engine.normPath(pv));
            }
        }
        return out;
    }

    static String plural(int n, String one, String many) { return String.format(Locale.US, "%,d", n) + " " + (n == 1 ? one : many); }

    /** Plain text: a heading per system, then its games. */
    static String text(Result r, String date) {
        StringBuilder b = new StringBuilder();
        b.append("My ES-DE games: ").append(plural(r.games.size(), "game", "games"))
                .append(" in ").append(plural(r.bySystem.size(), "system", "systems")).append('\n');
        b.append("Made with ES-DE Commander on ").append(date).append(". Not included: Android apps, emulators");
        b.append(r.hidden > 0 ? " and " + plural(r.hidden, "game", "games") + " hidden in ES-DE.\n" : ".\n");
        for (List<Game> l : r.bySystem.values()) {
            Game first = l.get(0);
            b.append('\n').append(first.systemName);
            if (!first.systemName.equalsIgnoreCase(first.system)) b.append(" (").append(first.system).append(')');
            b.append(": ").append(plural(l.size(), "game", "games")).append('\n');
            for (Game g : l) b.append("  ").append(g.title).append('\n');
        }
        return b.toString();
    }

    /** Spreadsheet (CSV, opens in Sheets/Excel): one row per game. */
    static String csv(Result r) {
        StringBuilder b = new StringBuilder("﻿System,System folder,Title,File\r\n");   // BOM: Excel reads it as UTF-8
        for (Game g : r.games)
            b.append(cell(g.systemName)).append(',').append(cell(g.system)).append(',')
                    .append(cell(g.title)).append(',').append(cell(g.file)).append("\r\n");
        return b.toString();
    }

    static String cell(String s) {
        // a leading = + - @ would make spreadsheets read the cell as a formula
        String v = s != null && s.length() > 0 && "=+-@".indexOf(s.charAt(0)) >= 0 ? "'" + s : s == null ? "" : s;
        return v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r") ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }
}
