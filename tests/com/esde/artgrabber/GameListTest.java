package com.esde.artgrabber;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Writer;
import java.util.*;

/** The game list against a small ES-DE setup: consoles, PC launchers, ports, apps, emulators, hidden games. */
public class GameListTest {
    static int fails = 0;
    static void check(boolean c, String w) { if (!c) { System.out.println("FAIL " + w); fails++; } else System.out.println("  ok  " + w); }
    static void write(File f, String t) throws IOException { f.getParentFile().mkdirs(); Writer w = new FileWriter(f); w.write(t); w.close(); }

    public static void main(String[] a) throws Exception {
        File R = new File(a[0]), roms = new File(R, "ROMs"), esde = new File(R, "ES-DE");
        write(new File(roms, "snes/Super Mario World (USA).sfc"), "x");
        write(new File(roms, "snes/The Legend of Zelda - A Link to the Past (USA).sfc"), "x");
        write(new File(roms, "snes/Chrono Trigger (USA).sfc"), "x");
        write(new File(roms, "snes/Secret Test ROM.sfc"), "x");
        write(new File(roms, "snes/readme.txt"), "x");
        write(new File(roms, "psx/Final Fantasy VII/FF7 (Disc 1).chd"), "x");
        write(new File(roms, "psx/Final Fantasy VII/FF7 (Disc 2).chd"), "x");
        write(new File(roms, "psx/Final Fantasy VII.m3u"), "Final Fantasy VII/FF7 (Disc 1).chd\nFinal Fantasy VII/FF7 (Disc 2).chd\n");
        write(new File(roms, "windows/Ooblets.epic"), "x");
        write(new File(roms, "ps2/DRAGON QUEST VIII.app"), "com.square_enix.dq8\n");
        write(new File(roms, "androidapps/Chrome.app"), "com.android.chrome\n");
        write(new File(roms, "emulators/RetroArch.app"), "com.retroarch\n");
        write(new File(roms, "streaming/Netflix.app"), "com.netflix\n");
        write(new File(roms, "androidgames/Stardew Valley.app"), "com.chucklefish.stardewvalley\n");
        write(new File(esde, "gamelists/snes/gamelist.xml"), "<?xml version=\"1.0\"?>\n<gameList>\n"
                + "\t<game>\n\t\t<path>./Chrono Trigger (USA).sfc</path>\n\t\t<name>Chrono Trigger</name>\n\t</game>\n"
                + "\t<game>\n\t\t<path>./Secret Test ROM.sfc</path>\n\t\t<name>Secret</name>\n\t\t<hidden>true</hidden>\n\t</game>\n</gameList>\n");
        write(new File(esde, "gamelists/ps2/gamelist.xml"), "<gameList>\n\t<game>\n\t\t<path>./DRAGON QUEST VIII.app</path>\n"
                + "\t\t<name>Dragon Quest VIII: Journey of the Cursed King</name>\n\t\t<altemulator>Android port</altemulator>\n\t</game>\n</gameList>\n");

        Engine e = new Engine(roms, esde, new File(esde, "downloaded_media"));
        e.extraAppSystems.add("streaming");   // an app category made in Categories
        String bundled = EsdeConfig.read(new File("assets/esde/es_systems.xml"));
        Map<String, String> names = GameList.fullNames(bundled, "<systemList><system><name>streaming</name><fullname>Streaming</fullname></system></systemList>");
        GameList.Result r = GameList.collect(e, names);
        Set<String> titles = new HashSet<String>();
        for (GameList.Game g : r.games) titles.add(g.title);
        System.out.println("    " + titles);
        check(r.games.size() == 7, "7 games listed: " + r.games.size());
        check(titles.contains("Chrono Trigger") && titles.contains("Dragon Quest VIII: Journey of the Cursed King"), "ES-DE's titles used");
        check(titles.contains("Super Mario World") && titles.contains("Ooblets") && titles.contains("Final Fantasy VII"), "cleaned file names otherwise; one entry per multi-disc game");
        check(titles.contains("Stardew Valley"), "Android games are games");
        check(!titles.contains("Chrome") && !titles.contains("RetroArch") && !titles.contains("Netflix"), "apps, emulators and app categories left out");
        check(!titles.contains("Secret") && r.hidden == 1, "games hidden in ES-DE left out");
        check(r.skippedSystems.containsAll(Arrays.asList("androidapps", "emulators", "streaming")), "skipped systems noted");

        String t = GameList.text(r, "30 Nov 2026");
        System.out.println(t);
        check(t.startsWith("My ES-DE games: 7 games in 5 systems"), "summary line");
        check(t.contains("Nintendo SNES (Super Nintendo)") || t.contains("Super Nintendo"), "systems by their full ES-DE names");
        int chrono = t.indexOf("  Chrono Trigger"), zelda = t.indexOf("  The Legend of Zelda"), mario = t.indexOf("  Super Mario World");
        check(chrono > 0 && chrono < zelda && zelda < mario, "alphabetical, ignoring \"The\"");

        String c = GameList.csv(r);
        check(c.startsWith("﻿System,System folder,Title,File\r\n") && c.split("\r\n").length == 8, "CSV: header and one row per game");
        check(c.contains("\"Dragon Quest VIII: Journey of the Cursed King\"") == false && c.contains(",ps2,Dragon Quest VIII: Journey of the Cursed King,DRAGON QUEST VIII.app"), "CSV row");
        check(GameList.cell("Tom, Jerry").equals("\"Tom, Jerry\"") && GameList.cell("Say \"hi\"").equals("\"Say \"\"hi\"\"\"") && GameList.cell("=SUM(1)").equals("'=SUM(1)"), "CSV quoting and formula safety");

        System.out.println(fails == 0 ? "GAMELIST TESTS OK" : fails + " FAILURES");
        if (fails > 0) System.exit(1);
    }
}
