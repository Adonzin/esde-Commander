package com.esde.artgrabber;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Writer;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;

/** EsdeConfig against a realistic ES-DE folder that already has user-made configuration. */
public class ConfigTest {
    static int fails = 0;

    static void check(boolean c, String w) {
        if (!c) { System.out.println("FAIL " + w); fails++; } else System.out.println("  ok  " + w);
    }

    static void write(File f, String t) throws IOException {
        f.getParentFile().mkdirs();
        Writer w = new FileWriter(f);
        w.write(t);
        w.close();
    }

    static String read(File f) { String s = EsdeConfig.read(f); return s == null ? "" : s; }

    static boolean wellFormed(File f) {
        try { DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f); return true; }
        catch (Exception e) { System.out.println("    xml error: " + e.getMessage()); return false; }
    }

    static EsdeConfig.Category cat(String name) { EsdeConfig.Category c = new EsdeConfig.Category(); c.name = name; return c; }

    public static void main(String[] a) throws Exception {
        File R = new File(a[0]);
        File esde = new File(R, "ES-DE"), roms = new File(R, "ROMs");
        roms.mkdirs();
        String userSystem = "<?xml version=\"1.0\"?>\n<systemList>\n    <system>\n        <name>dos</name>\n"
                + "        <fullname>DOS (moved to SD)</fullname>\n        <path>/storage/ABCD/ROMs/dos</path>\n"
                + "        <extension>.zip</extension>\n        <command label=\"DOSBox\">%EMULATOR_DOSBOX% %DATA%=%ROMSAF%</command>\n"
                + "        <platform>pc</platform>\n        <theme>dos</theme>\n    </system>\n</systemList>\n";
        write(new File(esde, "custom_systems/es_systems.xml"), userSystem);
        String settings = "<?xml version=\"1.0\"?>\n<bool name=\"ShowHelpPrompts\" value=\"true\" />\n"
                + "<string name=\"CollectionSystemsCustom\" value=\"Action\" />\n<string name=\"ThemeSet\" value=\"linear-es-de\" />\n";
        write(new File(esde, "settings/es_settings.xml"), settings);
        write(new File(esde, "collections/custom-Action.cfg"), "%ROMPATH%/snes/Contra III.sfc\n");

        EsdeConfig cfg = new EsdeConfig(esde, roms);
        File sys = cfg.systemsFile();

        // ---- names
        check(EsdeConfig.systemNameFor("Streaming & Video!").equals("streamingvideo"), "system name from display name");
        check(cfg.nameProblem("nes", null) != null && cfg.nameProblem("androidapps", null) != null, "ES-DE's own system names refused");
        check(cfg.nameProblem("dos", null) != null, "name of a system already in the custom file refused");
        new File(roms, "taken").mkdirs();
        check(cfg.nameProblem("taken", null) != null, "existing ROM folder refused");
        check(cfg.nameProblem("streaming", null) == null, "free name accepted");

        // ---- Android app category
        EsdeConfig.Category st = new EsdeConfig.Category();
        st.name = "streaming";
        st.fullName = "Streaming & Video";
        Map<String, String> apps = new LinkedHashMap<String, String>();
        apps.put("Netflix", "com.netflix.mediaclient");
        apps.put("YouTube: Kids?", "com.google.android.apps.youtube.kids");
        cfg.saveAppCategory(st, apps);
        String s1 = read(sys);
        check(s1.contains("<name>dos</name>") && s1.contains("/storage/ABCD/ROMs/dos"), "user's own custom system untouched");
        check(s1.contains(EsdeConfig.MARK + "\n    <system>\n        <name>streaming</name>"), "category added with its marker");
        check(s1.contains("<fullname>Streaming &amp; Video</fullname>") && s1.contains("%ANDROIDAPP%=%FILEINJECT%")
                && s1.contains("<theme>androidapps</theme>"), "same launch command and look as ES-DE's Android Apps");
        check(wellFormed(sys), "custom systems file is valid XML");
        check(read(new File(roms, "streaming/Netflix.app")).trim().equals("com.netflix.mediaclient"), "entry file holds the package name");
        check(new File(roms, "streaming/YouTube Kids.app").isFile(), "unsafe characters removed from file names");
        check(cfg.find(EsdeConfig.KIND_APPS, "streaming") != null, "category remembered");

        // ---- update: swap an app; user's own file in the folder survives
        write(new File(roms, "streaming/my notes.txt"), "mine");
        String beforeUpdate = read(sys);
        apps.remove("Netflix");
        apps.put("Plex", "com.plexapp.android");
        st.fullName = "Streaming";
        cfg.saveAppCategory(st, apps);
        check(!new File(roms, "streaming/Netflix.app").exists() && new File(roms, "streaming/Plex.app").isFile(), "apps added and removed");
        check(new File(roms, "streaming/my notes.txt").isFile(), "files the app didn't make are never deleted");
        String s2 = read(sys);
        check(s2.split("<name>streaming</name>", -1).length == 2 && s2.contains("<fullname>Streaming</fullname>"), "system replaced, not duplicated");
        check(cfg.apps(st).keySet().equals(new HashSet<String>(Arrays.asList("YouTube Kids", "Plex"))), "lists current apps");

        // ---- undo the update
        check(cfg.lastChange().contains("Streaming"), "knows the last change");
        cfg.undo();
        check(read(sys).equals(beforeUpdate), "undo restores the systems file exactly");
        check(new File(roms, "streaming/Netflix.app").isFile() && !new File(roms, "streaming/Plex.app").exists(), "undo restores the app entries");

        // ---- someone else's system with our name is never overwritten
        EsdeConfig.Category clash = new EsdeConfig.Category();
        clash.name = "dos";
        clash.fullName = "Clash";
        boolean refused = false;
        try { cfg.saveAppCategory(clash, apps); } catch (IOException e) { refused = true; }
        check(refused && read(sys).contains("DOS (moved to SD)"), "refuses to replace a system the user wrote");

        // ---- Moonlight
        EsdeConfig.Category ml = new EsdeConfig.Category();
        ml.name = "moonlight";
        ml.fullName = "Moonlight – Gaming PC";
        ml.pc = "GAMING-PC";
        cfg.saveMoonlightCategory(ml, Arrays.asList("Cyberpunk 2077", "Desktop", "Steam Big Picture"));
        String s3 = read(sys);
        check(s3.contains("%ANDROIDAPP%=com.limelight/com.limelight.ShortcutTrampoline %EXTRA_Name%=\"GAMING-PC\" %EXTRA_AppName%=\"%BASENAME%\""), "Moonlight launches directly with computer and game name");
        check(s3.contains("%ANDROIDAPP%=com.limelight.root/com.limelight.ShortcutTrampoline") && !EsdeConfig.systemBlock(s3, "moonlight").contains("%EMULATOR_"), "root build offered as alternative; no find rule needed");
        check(wellFormed(sys), "systems file still valid XML");
        check(new File(roms, "moonlight/Cyberpunk 2077.moonlight").isFile(), "one file per game, named like the game");
        check(read(cfg.findRulesFile()) == null || !read(cfg.findRulesFile()).contains("MOONLIGHT"), "no Moonlight find rule written");
        check(!EsdeConfig.moonlightNameOk("Halo: MCC") && EsdeConfig.moonlightNameOk("Halo MCC"), "names that can't be file names are detected");

        // ---- an old (2.3) Moonlight category: find-rule command plus our rule, repaired to the direct launch
        String oldSys = read(sys).replace(EsdeConfig.moonlightCommand("Moonlight", "com.limelight", "GAMING-PC")
                + EsdeConfig.moonlightCommand("Moonlight (root build)", "com.limelight.root", "GAMING-PC"),
                "        <command label=\"Moonlight\">%EMULATOR_MOONLIGHT% %EXTRA_Name%=\"GAMING-PC\" %EXTRA_AppName%=\"%BASENAME%\"</command>\n");
        check(oldSys.contains("%EMULATOR_MOONLIGHT%"), "test set-up: old command in place");
        write(sys, oldSys);
        write(cfg.findRulesFile(), "<?xml version=\"1.0\"?>\n<ruleList>\n    " + EsdeConfig.MARK + "\n    <emulator name=\"MOONLIGHT\">\n        <rule type=\"androidpackage\">\n"
                + "            <entry>com.limelight/com.limelight.ShortcutTrampoline</entry>\n        </rule>\n    </emulator>\n</ruleList>\n");
        check(cfg.repairMoonlight() == 1, "old Moonlight category repaired");
        check(!read(sys).contains("%EMULATOR_MOONLIGHT%") && read(sys).contains("%ANDROIDAPP%=com.limelight/") && wellFormed(sys), "repaired to direct launch");
        check(!read(cfg.findRulesFile()).contains("MOONLIGHT") && wellFormed(cfg.findRulesFile()), "old rule cleaned up");
        check(cfg.moonlightGames(ml).size() == 3, "games kept by the repair");
        check(cfg.repairMoonlight() == 0, "repair runs only once");

        EsdeConfig.Category ml2 = new EsdeConfig.Category();
        ml2.name = "moonlightlaptop";
        ml2.fullName = "Moonlight – Laptop";
        ml2.pc = "Laptop";
        cfg.saveMoonlightCategory(ml2, Collections.singletonList("Hades"));
        check(read(sys).contains("%EXTRA_Name%=\"Laptop\""), "second computer has its own category");
        cfg.delete(ml);
        check(!new File(roms, "moonlight").exists(), "deleting one: empty folder removed");
        cfg.delete(ml2);
        check(!read(sys).contains("moonlight"), "deleting the last removes the systems");

        // a Moonlight rule the user wrote is left alone
        String own = "<?xml version=\"1.0\"?>\n<ruleList>\n    <emulator name=\"MOONLIGHT\">\n        <rule type=\"androidpackage\">\n"
                + "            <entry>com.limelight.custom/com.limelight.ShortcutTrampoline</entry>\n        </rule>\n    </emulator>\n</ruleList>\n";
        write(cfg.findRulesFile(), own);
        cfg.saveMoonlightCategory(ml, Collections.singletonList("Desktop"));
        check(read(cfg.findRulesFile()).equals(own), "user's own Moonlight rule not touched");

        // ---- collection
        EsdeConfig.Category col = new EsdeConfig.Category();
        col.name = EsdeConfig.collectionNameFor("Media/Apps.");
        col.fullName = "Media Apps";
        col.separate = true;
        cfg.saveCollection(col, Arrays.asList(new File(roms, "androidapps/VLC.app"), new File(roms, "streaming/Plex.app")));
        check(col.name.equals("MediaApps") && cfg.collectionFile("MediaApps").isFile(), "collection file created with a safe name");
        check(read(cfg.collectionFile("MediaApps")).contains(new File(roms, "androidapps/VLC.app").getAbsolutePath()), "collection lists the entries");
        check("Action,MediaApps".equals(cfg.setting("CollectionSystemsCustom")), "collection switched on, existing ones kept: " + cfg.setting("CollectionSystemsCustom"));
        check("never".equals(cfg.setting("CollectionCustomGrouping")), "shown as its own item when asked");
        String set = read(cfg.settingsFile());
        check(set.contains("<string name=\"ThemeSet\" value=\"linear-es-de\" />") && set.contains("<bool name=\"ShowHelpPrompts\" value=\"true\" />"), "other settings untouched");
        check(read(new File(esde, "collections/custom-Action.cfg")).contains("Contra"), "existing collection untouched");
        write(cfg.collectionFile("MediaApps"), "%ROMPATH%/androidapps/VLC.app\n");   // as ES-DE rewrites it
        check(cfg.collectionEntries(col).contains(new File(roms, "androidapps/VLC.app").getAbsolutePath()), "%ROMPATH% paths understood");
        cfg.delete(col);
        check(!cfg.collectionFile("MediaApps").exists() && "Action".equals(cfg.setting("CollectionSystemsCustom")), "deleting switches it off again");

        // ---- Android ports in one of ES-DE's own systems (real bundled definitions)
        String bundled = EsdeConfig.read(new File("assets/esde/es_systems.xml"));
        check(bundled != null && PortSystems.parse(bundled).size() > 150, "ES-DE's bundled definitions read: " + (bundled == null ? 0 : PortSystems.parse(bundled).size()));
        boolean offersApps = false;
        for (PortSystems.Sys o : PortSystems.offered(bundled)) if (o.name.equals("androidapps")) offersApps = true;
        check(!offersApps && PortSystems.find(bundled, "ps2") != null, "console systems offered, app systems not");
        String ps2Original = PortSystems.find(bundled, "ps2").block;
        write(new File(esde, "settings/es_settings.xml"), read(new File(esde, "settings/es_settings.xml"))
                + "<bool name=\"AlternativeEmulatorPerGame\" value=\"false\" />\n");
        File gl = new File(esde, "gamelists/ps2/gamelist.xml");
        String scraped = "<?xml version=\"1.0\"?>\n<gameList>\n\t<alternativeEmulator>\n\t\t<label>NetherSX2 (Standalone)</label>\n\t</alternativeEmulator>\n"
                + "\t<game>\n\t\t<path>./Shadow of the Colossus.chd</path>\n\t\t<name>Shadow of the Colossus</name>\n\t</game>\n"
                + "\t<game>\n\t\t<path>./DRAGON QUEST VIII.app</path>\n\t\t<name>Dragon Quest VIII: Journey of the Cursed King</name>\n\t\t<rating>0.9</rating>\n\t</game>\n</gameList>\n";
        write(gl, scraped);
        new File(roms, "ps2").mkdirs();
        write(new File(roms, "ps2/Shadow of the Colossus.chd"), "x");
        String sysBeforePorts = read(sys);
        EsdeConfig.Category ps2 = new EsdeConfig.Category();
        ps2.name = "ps2";
        Map<String, String> ports = new LinkedHashMap<String, String>();
        ports.put("DRAGON QUEST VIII", "com.square_enix.android_googleplay.dq8j");
        ports.put("Final Fantasy X", "com.square_enix.android_googleplay.ffx");
        cfg.savePorts(ps2, ports, bundled);
        String ov = EsdeConfig.systemBlock(read(sys), "ps2");
        check(ov != null && EsdeConfig.isOurs(read(sys), ov) && wellFormed(sys), "PS2 definition copied into the custom file, valid XML");
        check(ov.contains("<path>%ROMPATH%/ps2</path>") && ov.contains("<theme>ps2</theme>") && ov.contains("Sony PlayStation 2"), "same folder, theme and name as ES-DE's");
        check(ov.contains(".iso .ISO") && ov.contains(" .app .APP</extension>"), ".app added to ES-DE's file types");
        java.util.regex.Matcher lm = java.util.regex.Pattern.compile("<command label=\"([^\"]*)\"").matcher(ov);
        List<String> labels = new ArrayList<String>();
        while (lm.find()) labels.add(lm.group(1));
        java.util.regex.Matcher om = java.util.regex.Pattern.compile("<command label=\"([^\"]*)\"").matcher(ps2Original);
        List<String> origLabels = new ArrayList<String>();
        while (om.find()) origLabels.add(om.group(1));
        check(labels.size() == origLabels.size() + 1 && labels.subList(0, origLabels.size()).equals(origLabels)
                && labels.get(labels.size() - 1).equals(PortSystems.LABEL), "ES-DE's emulators kept in order, Android port added last: " + labels.size());
        check(ov.contains("<command label=\"Android port\">%ANDROIDAPP%=%FILEINJECT%</command>"), "port launches like ES-DE's Android apps");
        check(read(new File(roms, "ps2/DRAGON QUEST VIII.app")).trim().equals("com.square_enix.android_googleplay.dq8j"), "port entry holds the package");
        String g1 = read(gl);
        check(wellFormed(gl), "gamelist still valid XML");
        check(PortSystems.isPort(g1, "DRAGON QUEST VIII.app") && g1.contains("<rating>0.9</rating>") && g1.contains("Journey of the Cursed King"),
                "existing entry gets the Android port option, its scraped data kept");
        check(PortSystems.isPort(g1, "Final Fantasy X.app") && g1.contains("<name>Final Fantasy X</name>"), "new entry added for a port ES-DE hadn't listed");
        check(g1.contains("NetherSX2 (Standalone)") && g1.contains("<path>./Shadow of the Colossus.chd</path>")
                && !PortSystems.isPort(g1, "Shadow of the Colossus.chd"), "real PS2 games and the system's emulator choice untouched");
        check(read(new File(esde, "settings/es_settings.xml")).contains("<bool name=\"AlternativeEmulatorPerGame\" value=\"true\" />")
                && read(new File(esde, "settings/es_settings.xml")).contains("ShowHelpPrompts"), "per-game emulator choice switched back on, other settings kept");
        check(cfg.find(EsdeConfig.KIND_PORTS, "ps2") != null && cfg.find(EsdeConfig.KIND_PORTS, "ps2").fullName.equals("Sony PlayStation 2"), "listed as a ports category");
        check(cfg.refreshPorts(bundled) == 0, "no refresh needed while ES-DE's definition is unchanged");

        // a newer ES-DE definition (after an app update) is picked up, ports kept
        String newer = bundled.replace("<command label=\"Play! (Standalone)\">", "<command label=\"NewEmu (Standalone)\">%EMULATOR_NEWEMU%</command>\n        <command label=\"Play! (Standalone)\">");
        check(cfg.refreshPorts(newer) == 1 && EsdeConfig.systemBlock(read(sys), "ps2").contains("NewEmu") && cfg.apps(ps2).size() == 2, "copy redone from a newer ES-DE definition");
        cfg.undo();
        check(!EsdeConfig.systemBlock(read(sys), "ps2").contains("NewEmu"), "and that can be undone");

        // take one out
        cfg.savePorts(ps2, Collections.singletonMap("Final Fantasy X", "com.square_enix.android_googleplay.ffx"), bundled);
        check(!new File(roms, "ps2/DRAGON QUEST VIII.app").exists() && !read(gl).contains("DRAGON QUEST VIII") && PortSystems.isPort(read(gl), "Final Fantasy X.app"),
                "removed port: its file and gamelist entry go");
        // remove them all: ES-DE's own definition comes back
        cfg.delete(cfg.find(EsdeConfig.KIND_PORTS, "ps2"));
        check(read(sys).equals(sysBeforePorts) && EsdeConfig.systemBlock(read(sys), "ps2") == null, "deleting puts ES-DE's own PS2 back");
        check(new File(roms, "ps2/Shadow of the Colossus.chd").isFile() && new File(roms, "ps2").isDirectory()
                && !new File(roms, "ps2/Final Fantasy X.app").exists(), "PS2 games and folder kept");
        check(read(gl).contains("Shadow of the Colossus") && !read(gl).contains("Final Fantasy X") && wellFormed(gl), "gamelist: ports gone, games kept");
        check(cfg.find(EsdeConfig.KIND_PORTS, "ps2") == null, "no longer listed");

        // with no gamelist yet, and a single-port save then undo
        gl.delete();
        String beforePs2 = read(sys);
        cfg.savePorts(ps2, Collections.singletonMap("Dragon Quest", "com.example.dq"), bundled);
        check(wellFormed(gl) && PortSystems.isPort(read(gl), "Dragon Quest.app"), "gamelist created when ES-DE hadn't made one");
        cfg.undo();
        check(!gl.exists() && read(sys).equals(beforePs2) && !new File(roms, "ps2/Dragon Quest.app").exists(), "undo removes everything again");

        // the user's own definition of a system is never replaced
        String ownGba = read(sys).replace("</systemList>", "    <system>\n        <name>gba</name>\n        <fullname>My GBA</fullname>\n"
                + "        <path>/x</path>\n        <extension>.gba</extension>\n        <command label=\"A\">%EMULATOR_X%</command>\n    </system>\n</systemList>");
        write(sys, ownGba);
        check(cfg.portsProblem("gba") != null, "system the user defined themself: explained, not changed");
        boolean refusedPorts = false;
        try { cfg.savePorts(cat("gba"), Collections.singletonMap("Port", "com.x"), bundled); } catch (IOException e) { refusedPorts = true; }
        check(refusedPorts && read(sys).equals(ownGba), "and saving there is refused");
        write(sys, beforePs2);

        // gamelist text helpers
        String amp = PortSystems.setPort(null, "Tom & Jerry.app", "Tom & Jerry");
        check(amp.contains("<path>./Tom &amp; Jerry.app</path>") && PortSystems.isPort(amp, "Tom & Jerry.app")
                && PortSystems.removeGame(amp, "Tom & Jerry.app").indexOf("<game>") < 0, "names with & handled");
        String twice = PortSystems.setPort(PortSystems.setPort(null, "A.app", "A"), "A.app", "A");
        check(twice.split("<game>", -1).length == 2 && twice.split("<altemulator>", -1).length == 2, "saving twice doesn't duplicate");

        // ---- undo a creation completely
        EsdeConfig.Category tools = new EsdeConfig.Category();
        tools.name = "tools";
        tools.fullName = "Tools";
        String beforeTools = read(sys);
        cfg.saveAppCategory(tools, Collections.singletonMap("Files", "com.google.android.documentsui"));
        cfg.undo();
        check(!new File(roms, "tools").exists() && read(sys).equals(beforeTools) && cfg.find(EsdeConfig.KIND_APPS, "tools") == null,
                "undoing a new category removes its folder, entries and system");
        check(wellFormed(sys), "systems file still valid after everything");

        System.out.println(fails == 0 ? "CONFIG TESTS OK" : fails + " FAILURES");
        if (fails > 0) System.exit(1);
    }
}
