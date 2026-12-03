package com.esde.artgrabber;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Writer;
import java.util.*;
import java.util.regex.*;

/** Emulators ES-DE doesn't know (Joey64 as the example), against ES-DE's real bundled definitions. */
public class EmulatorTest {
    static int fails = 0;
    static void check(boolean c, String w) { if (!c) { System.out.println("FAIL " + w); fails++; } else System.out.println("  ok  " + w); }
    static void write(File f, String t) throws IOException { f.getParentFile().mkdirs(); Writer w = new FileWriter(f); w.write(t); w.close(); }
    static String read(File f) { String s = EsdeConfig.read(f); return s == null ? "" : s; }
    static boolean wellFormed(File f) {
        try { javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f); return true; } catch (Exception e) { return false; }
    }
    /** ES-DE's gamelists put <alternativeEmulator> next to <gameList>: wrap to check. */
    static boolean gamelistOk(File f) {
        try {
            String t = read(f).replaceFirst("<\\?xml[^>]*\\?>", "");
            javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new java.io.ByteArrayInputStream(("<r>" + t + "</r>").getBytes("UTF-8")));
            return true;
        } catch (Exception e) { return false; }
    }
    static List<String> labels(String block) {
        List<String> out = new ArrayList<String>();
        Matcher m = Pattern.compile("<command label=\"([^\"]*)\">([^<]*)</command>").matcher(block);
        while (m.find()) out.add(m.group(1));
        return out;
    }
    static String command(String block, String label) {
        Matcher m = Pattern.compile("<command label=\"" + Pattern.quote(label) + "\">([^<]*)</command>").matcher(block);
        return m.find() ? EsdeConfig.unx(m.group(1)) : null;
    }

    public static void main(String[] a) throws Exception {
        File R = new File(a[0]), roms = new File(R, "ROMs"), esde = new File(R, "ES-DE");
        String bundled = EsdeConfig.read(new File("assets/esde/es_systems.xml"));
        write(new File(esde, "settings/es_settings.xml"), "<?xml version=\"1.0\"?>\n<string name=\"ROMDirectory\" value=\"" + roms + "\" />\n");
        File sys = new File(esde, "custom_systems/es_systems.xml");
        String mine = "<?xml version=\"1.0\"?>\n<systemList>\n    <system>\n        <name>gba</name>\n        <fullname>My GBA</fullname>\n"
                + "        <path>/x</path>\n        <extension>.gba</extension>\n        <command label=\"A\">%EMULATOR_X%</command>\n    </system>\n</systemList>\n";
        write(sys, mine);
        File n64gl = new File(esde, "gamelists/n64/gamelist.xml");
        write(n64gl, "<?xml version=\"1.0\"?>\n<alternativeEmulator>\n\t<label>M64Plus FZ (Standalone)</label>\n</alternativeEmulator>\n<gameList>\n"
                + "\t<game>\n\t\t<path>./Super Mario 64 (USA).z64</path>\n\t\t<name>Super Mario 64</name>\n\t</game>\n</gameList>\n");
        EsdeConfig cfg = new EsdeConfig(esde, roms).withBundled(bundled);

        // ---- Joey64 from its preset (its README: package, activity, VIEW + content URI)
        CustomEmulators.Emu j = CustomEmulators.preset("com.joeysretro.joey64");
        check(j != null && j.systems.contains("n64") && j.launch.contains("%DATA%=%ROMPROVIDER%"), "Joey64 preset filled in");
        check(j.commandBody().equals("%ANDROIDAPP%=com.joeysretro.joey64/com.joeysretro.joey64.MainActivity %ACTION%=android.intent.action.VIEW %DATA%=%ROMPROVIDER%"),
                "launch names the app directly, no find rule needed: " + j.commandBody());
        j.defaults.add("n64");
        String before = read(sys);
        cfg.saveEmulator(j, null);
        String n64 = EsdeConfig.systemBlock(read(sys), "n64"), dd = EsdeConfig.systemBlock(read(sys), "n64dd");
        check(n64 != null && dd != null && EsdeConfig.isOurs(read(sys), n64) && wellFormed(sys), "N64 and 64DD copied into the custom file, valid XML");
        check(read(sys).contains("<name>gba</name>") && read(sys).contains("My GBA"), "your own systems left as they were");
        List<String> orig = labels(PortSystems.find(bundled, "n64").block), now = labels(n64);
        check(now.size() == orig.size() + 1 && now.subList(0, orig.size()).equals(orig) && now.get(now.size() - 1).equals("Joey64 (Standalone)"),
                "ES-DE's emulators kept in order, Joey64 added last: " + now);
        check(command(n64, "Joey64 (Standalone)").equals(j.commandBody()), "command stored exactly");
        check(n64.contains("<path>%ROMPATH%/n64</path>") && n64.contains("<theme>n64</theme>") && n64.contains(".z64 .Z64"), "same folder, theme and file types");
        check(!read(new File(esde, "custom_systems/es_find_rules.xml")).contains("joey"), "no find rule written");
        check("Joey64 (Standalone)".equals(cfg.systemEmulator("n64")) && gamelistOk(n64gl) && read(n64gl).contains("Super Mario 64"),
                "N64 now uses Joey64; games kept");
        check(read(n64gl).indexOf("<alternativeEmulator>") < read(n64gl).indexOf("<gameList>") && read(n64gl).split("<alternativeEmulator>").length == 2,
                "written where ES-DE writes it, once");
        check(cfg.systemEmulator("n64dd") == null && !new File(esde, "gamelists/n64dd/gamelist.xml").exists(), "64DD: added as an option only");
        check(cfg.emulators().size() == 1 && cfg.emulators().get(0).defaults.contains("n64"), "listed in ES-DE/commander/emulators.json");

        // ---- same name as an emulator ES-DE already has there is refused
        CustomEmulators.Emu clash = j.copy();
        clash.label = "M64Plus FZ (Standalone)";
        check(cfg.emulatorProblem(clash, j) != null, "name ES-DE already uses there is refused");
        CustomEmulators.Emu dup = CustomEmulators.preset("com.joeysretro.joey64");
        check(cfg.emulatorProblem(dup, null) != null, "adding the same name twice is refused");

        // ---- a game set to Joey64 by hand in ES-DE follows a rename; the system's choice too
        write(n64gl, read(n64gl).replace("<name>Super Mario 64</name>", "<name>Super Mario 64</name>\n\t\t<altemulator>Joey64 (Standalone)</altemulator>"));
        CustomEmulators.Emu j2 = j.copy();
        j2.label = "Joey64 test build";
        cfg.saveEmulator(j2, j);
        check(command(EsdeConfig.systemBlock(read(sys), "n64"), "Joey64 test build") != null && command(EsdeConfig.systemBlock(read(sys), "n64"), "Joey64 (Standalone)") == null,
                "renamed in the system");
        check(read(n64gl).contains("<altemulator>Joey64 test build</altemulator>") && "Joey64 test build".equals(cfg.systemEmulator("n64")) && gamelistOk(n64gl),
                "game and system choices follow the rename");

        // ---- not the default any more: ES-DE's own choice comes back
        CustomEmulators.Emu j3 = j2.copy();
        j3.defaults.clear();
        cfg.saveEmulator(j3, j2);
        check(cfg.systemEmulator("n64") == null && read(n64gl).contains("<altemulator>Joey64 test build</altemulator>"), "no longer the system's emulator; per-game choice kept");

        // ---- a generic emulator: path in an extra with quotes, extra file types, clear task, ports in the same system
        EsdeConfig.Category ps2 = new EsdeConfig.Category();
        ps2.name = "ps2";
        cfg.savePorts(ps2, Collections.singletonMap("DRAGON QUEST VIII", "com.square_enix.dq8"), bundled);
        CustomEmulators.Emu x = new CustomEmulators.Emu();
        x.label = "AetherSX2 fork (Standalone)";
        x.pkg = "xyz.example.aether";
        x.activity = "xyz.aethersx2.android.EmulationActivity";
        x.launch = "%EXTRA_bootPath%=%ROMSAF% %EXTRA_note%=\"hello world\"";
        x.extensions = "elf, .IRX";
        x.clearTask = true;
        x.systems.add("ps2");
        check(cfg.emulatorProblem(x, null) == null, "valid: " + cfg.emulatorProblem(x, null));
        cfg.saveEmulator(x, null);
        String p2 = EsdeConfig.systemBlock(read(sys), "ps2");
        List<String> pl = labels(p2);
        check(pl.contains("Android port") && pl.get(pl.size() - 1).equals("AetherSX2 fork (Standalone)") && wellFormed(sys), "ports and emulator together in PS2: " + pl);
        check(command(p2, x.label).equals("%ANDROIDAPP%=xyz.example.aether/xyz.aethersx2.android.EmulationActivity %ACTIVITY_CLEAR_TASK% %ACTIVITY_CLEAR_TOP% %EXTRA_bootPath%=%ROMSAF% %EXTRA_note%=\"hello world\""),
                "quotes survive the XML: " + command(p2, x.label));
        check(p2.contains(" .irx .IRX") && p2.split("\\.elf ").length == 2 && p2.contains(".app .APP"), "new file types added in both cases, ones ES-DE has not repeated");
        check(cfg.refreshOverrides(bundled) == 0, "nothing to refresh while ES-DE's definitions are unchanged");
        String newer = bundled.replace("<command label=\"Play! (Standalone)\">", "<command label=\"NewEmu (Standalone)\">%EMULATOR_NEWEMU%</command>\n        <command label=\"Play! (Standalone)\">");
        check(cfg.refreshOverrides(newer) == 1 && labels(EsdeConfig.systemBlock(read(sys), "ps2")).contains("NewEmu (Standalone)")
                && labels(EsdeConfig.systemBlock(read(sys), "ps2")).contains("AetherSX2 fork (Standalone)"), "newer ES-DE definition picked up, additions kept");
        cfg.undo();

        // removing the ports keeps the emulator; removing the emulator then puts ES-DE's PS2 back
        cfg.delete(cfg.find(EsdeConfig.KIND_PORTS, "ps2"));
        p2 = EsdeConfig.systemBlock(read(sys), "ps2");
        check(p2 != null && !labels(p2).contains("Android port") && labels(p2).contains(x.label) && !p2.contains(".app .APP"), "ports gone, emulator stays");
        cfg.deleteEmulator(x);
        check(EsdeConfig.systemBlock(read(sys), "ps2") == null, "last addition gone: ES-DE's own PS2 again");

        // ---- refusals
        // ---- a system you (or another app) defined yourself: only with your OK, one marked line, nothing else changed
        CustomEmulators.Emu g = CustomEmulators.preset("com.joeysretro.joey64");
        g.label = "Joey GBA"; g.systems.clear(); g.systems.add("gba"); g.defaults.add("gba");
        String ownBefore = read(sys);
        check(cfg.emulatorProblem(g, null) == null && cfg.ownDefinitions(g.systems).equals(Collections.singletonList("gba")), "own definition found, not an error");
        boolean refusedOwn = false;
        try { cfg.saveEmulator(g, null); } catch (IOException ex) { refusedOwn = true; }
        check(refusedOwn && read(sys).equals(ownBefore), "not changed without your OK");
        cfg.saveEmulator(g, null, true);
        String gba = EsdeConfig.systemBlock(read(sys), "gba");
        check(gba.contains("<fullname>My GBA</fullname>") && labels(gba).equals(Arrays.asList("A", "Joey GBA")) && wellFormed(sys), "line added after your own: " + labels(gba));
        check(gba.contains("</command>" + EsdeConfig.LINE_MARK) && !EsdeConfig.isOurs(read(sys), gba), "marked line; still your definition");
        check(read(sys).replace("        " + g.commandXml() + EsdeConfig.LINE_MARK + "\n", "").equals(ownBefore), "nothing else in the file changed");
        check("Joey GBA".equals(cfg.systemEmulator("gba")), "made the system's emulator");
        CustomEmulators.Emu clashOwn = CustomEmulators.preset("com.joeysretro.joey64");
        clashOwn.label = "A"; clashOwn.systems.clear(); clashOwn.systems.add("gba");
        check(cfg.emulatorProblem(clashOwn, null) != null, "your definition's names count as taken");
        CustomEmulators.Emu g2 = g.copy();
        g2.label = "Joey GBA 2";
        cfg.saveEmulator(g2, g);
        check(labels(EsdeConfig.systemBlock(read(sys), "gba")).equals(Arrays.asList("A", "Joey GBA 2")) && "Joey GBA 2".equals(cfg.systemEmulator("gba")), "rename: your OK isn't asked again");
        cfg.deleteEmulator(g2);
        check(read(sys).equals(ownBefore) && cfg.systemEmulator("gba") == null, "removed: your definition exactly as it was");
        CustomEmulators.Emu bad = CustomEmulators.preset("com.joeysretro.joey64");
        bad.label = "Bad"; bad.launch = "%EXTRA_x%=\"open";
        check(cfg.emulatorProblem(bad, null) != null, "unclosed quote refused");
        bad.launch = "%EMULATOR_FOO% %DATA%=%ROM%";
        check(cfg.emulatorProblem(bad, null) != null, "%EMULATOR_% in the launch refused");
        bad.launch = ""; bad.pkg = "not a package";
        check(cfg.emulatorProblem(bad, null) != null, "no app refused");
        bad.pkg = "a.b"; bad.extensions = ".z64 <x>";
        check(cfg.emulatorProblem(bad, null) != null, "bad file type refused");

        // ---- "launch like" offers ES-DE's standalone emulators of those systems, not RetroArch cores
        List<String[]> ways = CustomEmulators.knownWays(Arrays.asList(PortSystems.find(bundled, "n64")));
        boolean fz = false, ra = false;
        for (String[] w : ways) { if (w[0].equals("M64Plus FZ (Standalone)") && w[1].equals("%ACTION%=android.intent.action.VIEW %DATA%=%ROMSAF%")) fz = true; if (w[1].contains("LIBRETRO")) ra = true; }
        check(fz && !ra, "\"launch like\" lists the standalone emulators: " + ways.size());

        // ---- remove Joey64: everything back to ES-DE's own
        cfg.deleteEmulator(cfg.emulators().get(0));
        check(read(sys).equals(before) && cfg.emulators().isEmpty() && !new File(esde, "commander/emulators.json").exists(), "removed: custom file exactly as before");
        check(!read(n64gl).contains("Joey64") && read(n64gl).contains("Super Mario 64") && gamelistOk(n64gl), "games set to it go back to the system's emulator");
        cfg.undo();
        check(read(sys).contains("Joey64 test build") && cfg.emulators().size() == 1 && read(n64gl).contains("<altemulator>Joey64 test build</altemulator>"), "and undo brings it back");

        System.out.println(fails == 0 ? "EMULATOR TESTS OK" : fails + " FAILURES");
        if (fails > 0) System.exit(1);
    }
}
