package com.esde.artgrabber;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Emulators screen: emulators ES-DE doesn't know (new ones, forks, test builds) added to ES-DE's systems.
 * The file work is in EsdeConfig / CustomEmulators; this is the screens and what only Android can tell (installed
 * apps and which of their screens open game files).
 */
class EmulatorsScreen {
    private final MainActivity a;
    private final CategoriesScreen pickers;
    private Dialog screen;
    private ListView list;
    private TextView undoText;
    private final List<CustomEmulators.Emu> shown = new ArrayList<CustomEmulators.Emu>();

    EmulatorsScreen(MainActivity a) { this.a = a; this.pickers = new CategoriesScreen(a); }

    private EsdeConfig cfg() { return new EsdeConfig(a.esdeDir, a.romDir).withBundled(a.esdeBundled()); }

    void open() {
        if (!a.canUseStorage()) { a.refreshAccessCard(); a.toast("Allow file access first."); return; }
        if (a.esdeDir == null || a.romDir == null) { a.toast("Set your ROMs folder and let the app find ES-DE first (Folders card)."); return; }
        screen = new Dialog(a, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(MainActivity.BG);
        root.setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(12));

        LinearLayout top = a.row();
        LinearLayout titles = new LinearLayout(a);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(a.text("Emulators", 22, MainActivity.TEXT, true));
        titles.addView(a.text("Emulators ES-DE doesn't know yet, added to its systems", 13, MainActivity.MUTED, false));
        a.addWeighted(top, titles, 1, 0);
        Button done = a.button("Done", true);
        top.addView(done);
        root.addView(top);

        TextView warn = a.text("Close ES-DE before making changes (swipe it away from recent apps). Changes appear the next "
                + "time you open ES-DE: choose the emulator in Other settings → Alternative emulators, or per game "
                + "(Edit this game's metadata → Alternative emulator).", 13, MainActivity.WARN, false);
        warn.setBackground(a.box(Color.parseColor("#3A2A12"), MainActivity.WARN, 10, 1));
        warn.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8));
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, -2);
        wlp.topMargin = a.dp(10);
        root.addView(warn, wlp);

        Button add = a.button("+ Add an emulator", true);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
        alp.topMargin = a.dp(10);
        root.addView(add, alp);

        TextView empty = a.text("None added yet.", 14, MainActivity.MUTED, false);
        empty.setPadding(a.dp(4), a.dp(16), 0, 0);
        root.addView(empty);
        list = new ListView(a);
        list.setEmptyView(empty);
        list.setDivider(null);
        list.setSelector(a.box(Color.TRANSPARENT, Color.WHITE, 10, 2));
        list.setDrawSelectorOnTop(true);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout bottom = a.row();
        bottom.setPadding(0, a.dp(8), 0, 0);
        undoText = a.text("", 13, MainActivity.MUTED, false);
        a.addWeighted(bottom, undoText, 1, 0);
        Button undo = a.button("Undo last change", false);
        bottom.addView(undo);
        root.addView(bottom);

        done.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { screen.dismiss(); } });
        add.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickApp(null, null); } });
        undo.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { undo(); } });
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) { menu(shown.get(pos)); }
        });
        screen.setContentView(root);
        screen.show();
        refresh();
        add.requestFocus();
    }

    private void refresh() {
        EsdeConfig cfg = cfg();
        shown.clear();
        shown.addAll(cfg.emulators());
        List<String> rows = new ArrayList<String>();
        for (CustomEmulators.Emu e : shown) {
            StringBuilder b = new StringBuilder(e.label);
            b.append("\n").append(systemNames(e.systems, e.defaults, cfg));
            b.append("\n").append(e.pkg).append(installed(e.pkg) ? "" : "   ·  NOT INSTALLED");
            rows.add(b.toString());
        }
        list.setAdapter(new ArrayAdapter<String>(a, android.R.layout.simple_list_item_1, rows) {
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                TextView tv = (TextView) super.getView(pos, cv, parent);
                tv.setTextColor(MainActivity.TEXT);
                tv.setPadding(a.dp(12), a.dp(10), a.dp(12), a.dp(10));
                return tv;
            }
        });
        String last = cfg.lastChange();
        undoText.setText(last == null ? "Nothing to undo" : "Last change: " + last);
    }

    private String systemNames(Set<String> systems, Set<String> defaults, EsdeConfig cfg) {
        StringBuilder b = new StringBuilder();
        for (String s : systems) {
            PortSystems.Sys sys = cfg.bundledXml == null ? null : PortSystems.find(cfg.bundledXml, s);
            if (b.length() > 0) b.append(", ");
            b.append(sys == null ? s : sys.fullName);
            if (defaults.contains(s)) b.append(" (used for all games)");
        }
        return b.length() == 0 ? "No systems" : b.toString();
    }

    private boolean installed(String pkg) {
        try { a.getPackageManager().getPackageInfo(pkg, 0); return true; } catch (Exception e) { return false; }
    }

    private void menu(final CustomEmulators.Emu e) {
        final String[] items = {"Change settings", "Remove from ES-DE"};
        a.dialog().setTitle(e.label).setItems(items, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                if (w == 0) form(e.copy(), e, null);
                else confirmRemove(e);
            }
        }).setNegativeButton("Close", null).show();
    }

    private void confirmRemove(final CustomEmulators.Emu e) {
        a.dialog().setTitle("Remove " + e.label + "?")
                .setMessage("It's taken out of " + systemNames(e.systems, Collections.<String>emptySet(), cfg())
                        + ". Games set to it go back to the system's emulator. The app itself stays installed. You can undo.")
                .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        save("Removing…", new CategoriesScreen.Job() {
                            public String run() throws IOException { cfg().deleteEmulator(e); return "Removed " + e.label + "."; }
                        });
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void undo() {
        final EsdeConfig cfg = cfg();
        final String last = cfg.lastChange();
        if (last == null) { a.toast("Nothing to undo."); return; }
        a.dialog().setTitle("Undo?").setMessage("Undo \"" + last + "\"? Every file it changed is put back.")
                .setPositiveButton("Undo", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        save("Undoing…", new CategoriesScreen.Job() {
                            public String run() throws IOException { String u = cfg.undo(); return u == null ? "Nothing to undo." : "Undone: " + u; }
                        });
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    // ================================================================ adding / changing

    /** Step 1: the emulator's app (then the form). */
    private void pickApp(final CustomEmulators.Emu w, final Runnable after) {
        pickers.background("Finding your apps…", new Runnable() {
            public void run() {
                PackageManager pm = a.getPackageManager();
                Map<String, CategoriesScreen.Item> byPkg = new LinkedHashMap<String, CategoriesScreen.Item>();
                for (String cat : new String[]{Intent.CATEGORY_LAUNCHER, "android.intent.category.LEANBACK_LAUNCHER"}) {
                    for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
                        String pkg = r.activityInfo.packageName;
                        if (byPkg.containsKey(pkg) || pkg.equals(a.getPackageName())) continue;
                        String label = String.valueOf(r.activityInfo.applicationInfo.loadLabel(pm));
                        byPkg.put(pkg, new CategoriesScreen.Item(pkg, label, (CustomEmulators.preset(pkg) != null ? "known · " : "") + pkg));
                    }
                }
                final List<CategoriesScreen.Item> items = new ArrayList<CategoriesScreen.Item>(byPkg.values());
                Collections.sort(items, new Comparator<CategoriesScreen.Item>() {
                    public int compare(CategoriesScreen.Item x, CategoriesScreen.Item y) { return x.label.compareToIgnoreCase(y.label); }
                });
                a.ui.post(new Runnable() {
                    public void run() {
                        pickers.pickOne("Which app is the emulator?", items, new CategoriesScreen.Picked() {
                            public void picked(List<CategoriesScreen.Item> sel) {
                                CategoriesScreen.Item it = sel.get(0);
                                if (w != null) {   // changing the app of one being edited
                                    w.pkg = it.key;
                                    w.activity = gameActivity(it.key);
                                    if (after != null) after.run();
                                    return;
                                }
                                CustomEmulators.Emu e = CustomEmulators.preset(it.key);
                                boolean known = e != null;
                                if (e == null) {
                                    e = new CustomEmulators.Emu();
                                    e.pkg = it.key;
                                    e.label = it.label + " (Standalone)";
                                    e.activity = gameActivity(it.key);
                                    e.launch = CustomEmulators.WAYS[0][1];
                                } else if (!activityExists(e.pkg, e.activity)) {
                                    e.activity = gameActivity(e.pkg);   // a build that renamed its screen
                                }
                                if (known) e.defaults.addAll(e.systems);
                                form(e, null, known ? "Filled in from " + it.label + "'s own instructions for frontends. Check the systems, then Save." : null);
                            }
                        });
                    }
                });
            }
        });
    }

    /** The app's screen that opens game files (first that takes a VIEW intent), or "" for its main screen. */
    String gameActivity(String pkg) {
        List<String> v = viewActivities(pkg);
        return v.isEmpty() ? "" : v.get(0);
    }

    List<String> viewActivities(String pkg) {
        Set<String> out = new LinkedHashSet<String>();
        PackageManager pm = a.getPackageManager();
        String[] types = {"application/octet-stream", "application/zip", "*/*"};
        for (String scheme : new String[]{"content://com.esde.test/game.bin", "file:///sdcard/game.bin"}) {
            for (String t : types) {
                Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(scheme), t).setPackage(pkg);
                try {
                    for (ResolveInfo r : pm.queryIntentActivities(i, 0)) if (r.activityInfo.exported) out.add(r.activityInfo.name);
                } catch (Exception ignored) { }
            }
        }
        return new ArrayList<String>(out);
    }

    private boolean activityExists(String pkg, String activity) {
        if (activity == null || activity.isEmpty()) return true;
        for (String[] x : allActivities(pkg)) if (x[0].equals(activity)) return true;
        return false;
    }

    /** {class name, note} for every screen other apps may open. */
    List<String[]> allActivities(String pkg) {
        List<String[]> out = new ArrayList<String[]>();
        Set<String> view = new HashSet<String>(viewActivities(pkg));
        try {
            PackageInfo pi = a.getPackageManager().getPackageInfo(pkg, PackageManager.GET_ACTIVITIES);
            if (pi.activities != null) for (ActivityInfo ai : pi.activities) {
                if (!ai.exported || !ai.enabled) continue;
                out.add(new String[]{ai.name, view.contains(ai.name) ? "opens game files" : ""});
            }
        } catch (Exception ignored) { }
        Collections.sort(out, new Comparator<String[]>() {
            public int compare(String[] x, String[] y) { return (y[1].isEmpty() ? 0 : 1) - (x[1].isEmpty() ? 0 : 1); }
        });
        return out;
    }

    private String appLabel(String pkg) {
        try {
            PackageManager pm = a.getPackageManager();
            return String.valueOf(pm.getApplicationInfo(pkg, 0).loadLabel(pm));
        } catch (Exception e) { return pkg; }
    }

    /** The settings form. old: the saved emulator when changing one, else null. */
    private void form(final CustomEmulators.Emu w, final CustomEmulators.Emu old, String note) {
        final EsdeConfig cfg = cfg();
        if (cfg.bundledXml == null) { a.toast("Couldn't read ES-DE's system list."); return; }
        ScrollView sv = new ScrollView(a);
        LinearLayout f = new LinearLayout(a);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(a.dp(20), a.dp(4), a.dp(20), a.dp(4));
        sv.addView(f);
        if (note != null) {
            TextView n = a.text(note, 13, MainActivity.ACCENT, false);
            n.setPadding(0, 0, 0, a.dp(8));
            f.addView(n);
        }
        f.addView(a.text("Name in ES-DE", 13, MainActivity.MUTED, false));
        final EditText name = new EditText(a);
        name.setSingleLine(true);
        name.setText(w.label);
        f.addView(name);

        final Button app = a.button("", false), activity = a.button("", false), systems = a.button("", false), way = a.button("", false);
        final CheckBox useAll = a.checkbox("Use it for every game in these systems (you can still pick per game)");
        final CheckBox fresh = a.checkbox("Start it fresh every time (closes a game it already has open)");
        final EditText exts = new EditText(a);
        exts.setSingleLine(true);
        exts.setHint("Extra file types it takes (optional), e.g. .chd .rvz");
        exts.setText(w.extensions);
        final TextView preview = a.text("", 12, MainActivity.MUTED, false);
        preview.setTypeface(Typeface.MONOSPACE);
        preview.setTextIsSelectable(true);
        useAll.setChecked(!w.defaults.isEmpty());
        fresh.setChecked(w.clearTask);

        for (View v : new View[]{app, activity, systems, way}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = a.dp(6);
            f.addView(v, lp);
        }
        f.addView(useAll);
        f.addView(fresh);
        f.addView(exts);
        TextView pl = a.text("What ES-DE will run:", 13, MainActivity.MUTED, false);
        pl.setPadding(0, a.dp(8), 0, 0);
        f.addView(pl);
        f.addView(preview);

        final Runnable update = new Runnable() {
            public void run() {
                w.clearTask = fresh.isChecked();
                app.setText("App: " + appLabel(w.pkg) + (installed(w.pkg) ? "" : " (not installed)"));
                activity.setText("Screen: " + (w.activity == null || w.activity.isEmpty() ? "the app's main screen" : shortClass(w.activity, w.pkg)));
                systems.setText("Systems: " + systemNames(w.systems, Collections.<String>emptySet(), cfg));
                way.setText("Gets the game: " + wayName(w.launch));
                preview.setText(w.commandBody());
            }
        };
        update.run();
        fresh.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean c) { update.run(); }
        });

        app.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickApp(w, update); } });
        activity.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickActivity(w, update); } });
        systems.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickSystems(w, cfg, update); } });
        way.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickWay(w, cfg, update); } });

        final AlertDialog dlg = a.dialog().setTitle(old == null ? "Add an emulator" : "Change " + old.label).setView(sv)
                .setPositiveButton("Save", null).setNegativeButton("Cancel", null).show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                w.label = name.getText().toString().trim();
                w.extensions = exts.getText().toString().trim();
                w.clearTask = fresh.isChecked();
                w.defaults.clear();
                if (useAll.isChecked()) w.defaults.addAll(w.systems);
                String problem = cfg.emulatorProblem(w, old);
                if (problem != null) {
                    a.dialog().setTitle("Not saved yet").setMessage(problem).setPositiveButton("OK", null).show();
                    return;
                }
                final CustomEmulators.Emu e = w.copy();
                List<String> own = cfg.ownDefinitions(e.systems);
                if (old != null) own.removeAll(old.systems);
                if (own.isEmpty()) { dlg.dismiss(); store(cfg, e, old, false); return; }
                String names = systemNames(new LinkedHashSet<String>(own), Collections.<String>emptySet(), cfg);
                a.dialog().setTitle("Add to your own " + names + " entry?")
                        .setMessage("Your custom systems file (ES-DE/custom_systems/es_systems.xml) already has its own entry for "
                                + names + ", made by you or another app, so ES-DE uses that one instead of its built-in one.\n\n"
                                + "The app can add " + e.label + " to it as one extra launch option, after the ones already there. "
                                + "That line is marked, so changing or removing the emulator later only touches that line. "
                                + "Nothing else in the entry changes, and you can undo."
                                + (e.extensions.trim().isEmpty() ? "" : "\n\nThe extra file types aren't added to your own entry: "
                                + "add them to its <extension> list yourself if it needs them."))
                        .setPositiveButton("Add it", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int x) { dlg.dismiss(); store(cfg, e, old, true); }
                        }).setNegativeButton("Cancel", null).show();
            }
        });
        name.requestFocus();
    }

    private void store(final EsdeConfig cfg, final CustomEmulators.Emu e, final CustomEmulators.Emu old, final boolean intoOwn) {
        save("Saving " + e.label + "…", new CategoriesScreen.Job() {
            public String run() throws IOException {
                cfg.saveEmulator(e, old, intoOwn);
                return e.label + " is in " + systemNames(e.systems, e.defaults, cfg) + ". Close ES-DE completely and open it again.";
            }
        });
    }

    static String shortClass(String activity, String pkg) {
        return activity.startsWith(pkg + ".") ? activity.substring(pkg.length()) : activity;
    }

    static String wayName(String launch) {
        String l = launch == null ? "" : launch.trim();
        for (String[] x : CustomEmulators.WAYS) if (x[1].equals(l)) return x[0].replaceAll(" \\(.*", "");
        if (l.matches("%EXTRA_[^%]+%=%ROM%")) return "file path in the extra \"" + l.replaceAll("%EXTRA_([^%]+)%.*", "$1") + "\"";
        return "custom";
    }

    private void pickActivity(final CustomEmulators.Emu w, final Runnable update) {
        final List<String[]> acts = allActivities(w.pkg);
        final List<CategoriesScreen.Item> items = new ArrayList<CategoriesScreen.Item>();
        items.add(new CategoriesScreen.Item("", "The app's main screen", "what its icon opens"));
        for (String[] x : acts) items.add(new CategoriesScreen.Item(x[0], shortClass(x[0], w.pkg), x[1].isEmpty() ? null : x[1]));
        pickers.pickOne("Which screen gets the game?", items, new CategoriesScreen.Picked() {
            public void picked(List<CategoriesScreen.Item> sel) { w.activity = sel.get(0).key; update.run(); }
        });
    }

    private void pickSystems(final CustomEmulators.Emu w, EsdeConfig cfg, final Runnable update) {
        List<PortSystems.Sys> all = PortSystems.offered(cfg.bundledXml);
        Collections.sort(all, new Comparator<PortSystems.Sys>() {
            public int compare(PortSystems.Sys x, PortSystems.Sys y) { return x.fullName.compareToIgnoreCase(y.fullName); }
        });
        List<CategoriesScreen.Item> items = new ArrayList<CategoriesScreen.Item>();
        for (PortSystems.Sys s : all) items.add(new CategoriesScreen.Item(s.name, s.fullName, s.name));
        pickers.tickList("Which systems should it run?", items, new HashSet<String>(w.systems), new CategoriesScreen.Picked() {
            public void picked(List<CategoriesScreen.Item> sel) {
                w.systems.clear();
                for (CategoriesScreen.Item it : sel) w.systems.add(it.key);
                update.run();
            }
        });
    }

    private void pickWay(final CustomEmulators.Emu w, final EsdeConfig cfg, final Runnable update) {
        final List<String> labels = new ArrayList<String>();
        for (String[] x : CustomEmulators.WAYS) labels.add(x[0]);
        labels.add("The same way as another emulator… (for forks and new builds)");
        labels.add("Write it myself…");
        a.dialog().setTitle("How does it get the game?").setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int which) {
                int n = CustomEmulators.WAYS.length;
                if (which == 2) askExtraName(w, update);
                else if (which < n) { w.launch = CustomEmulators.WAYS[which][1]; update.run(); }
                else if (which == n) likeAnother(w, cfg, update);
                else writeOwn(w, update);
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void askExtraName(final CustomEmulators.Emu w, final Runnable update) {
        final EditText et = new EditText(a);
        et.setSingleLine(true);
        et.setHint("e.g. ROM, bootPath, gamePath");
        String cur = w.launch == null ? "" : w.launch.replaceAll("^%EXTRA_([^%]+)%=%ROM%$", "$1");
        et.setText(cur.equals(w.launch) ? "" : cur);
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(a.dp(20), 0, a.dp(20), 0);
        wrap.addView(a.text("The extra's name, from the emulator's instructions for frontends.", 13, MainActivity.MUTED, false));
        wrap.addView(et);
        a.dialog().setTitle("Extra name").setView(wrap).setPositiveButton("OK", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int x) {
                String nm = et.getText().toString().trim().replaceAll("[^A-Za-z0-9_.]", "");
                if (nm.isEmpty()) return;
                w.launch = "%EXTRA_" + nm + "%=%ROM%";
                update.run();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void likeAnother(final CustomEmulators.Emu w, EsdeConfig cfg, final Runnable update) {
        List<PortSystems.Sys> sys = new ArrayList<PortSystems.Sys>();
        if (w.systems.isEmpty()) sys.addAll(PortSystems.offered(cfg.bundledXml));
        else for (String s : w.systems) { PortSystems.Sys x = PortSystems.find(cfg.bundledXml, s); if (x != null) sys.add(x); }
        final List<String[]> ways = CustomEmulators.knownWays(sys);
        if (ways.isEmpty()) { a.toast("ES-DE has no standalone emulators for those systems. Choose a way above or write it yourself."); return; }
        List<CategoriesScreen.Item> items = new ArrayList<CategoriesScreen.Item>();
        for (int i = 0; i < ways.size(); i++) items.add(new CategoriesScreen.Item(String.valueOf(i), ways.get(i)[0], null));
        pickers.pickOne("Takes games like…", items, new CategoriesScreen.Picked() {
            public void picked(List<CategoriesScreen.Item> sel) {
                w.launch = ways.get(Integer.parseInt(sel.get(0).key))[1];
                // the clear-task flags are a checkbox here
                if (w.launch.contains("%ACTIVITY_CLEAR_TASK%")) w.clearTask = true;
                w.launch = w.launch.replace("%ACTIVITY_CLEAR_TASK%", "").replace("%ACTIVITY_CLEAR_TOP%", "").replaceAll("\\s+", " ").trim();
                update.run();
            }
        });
    }

    private void writeOwn(final CustomEmulators.Emu w, final Runnable update) {
        final EditText et = new EditText(a);
        et.setText(w.launch);
        et.setTypeface(Typeface.MONOSPACE);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(a.dp(20), 0, a.dp(20), 0);
        wrap.addView(a.text("Everything after the app, in ES-DE's launch syntax: %ACTION%=…, %DATA%=%ROMPROVIDER% / %ROMSAF% / %ROM%, "
                + "%CATEGORY%=…, %MIMETYPE%=…, %EXTRA_name%=…, %EXTRABOOL_name%=true, %EXTRAINTEGER_name%=1. "
                + "Values with spaces go in quotes.", 12, MainActivity.MUTED, false));
        wrap.addView(et);
        a.dialog().setTitle("Launch settings").setView(wrap).setPositiveButton("OK", new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int x) {
                w.launch = et.getText().toString().replaceAll("\\s+", " ").trim();
                update.run();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void save(String busy, final CategoriesScreen.Job job) {
        final AlertDialog wait = a.dialog().setMessage(busy).setCancelable(false).show();
        new Thread(new Runnable() {
            public void run() {
                String msg;
                boolean ok = true;
                try { msg = job.run(); }
                catch (Exception e) { msg = "Couldn't save: " + e.getMessage(); ok = false; }
                final String fm = msg;
                final boolean fok = ok;
                a.ui.post(new Runnable() {
                    public void run() {
                        wait.dismiss();
                        if (fok) a.toast(fm);
                        else a.dialog().setTitle("Emulators").setMessage(fm).setPositiveButton("OK", null).show();
                        a.appendLog("  ▤ " + fm);
                        if (screen != null && screen.isShowing()) refresh();
                    }
                });
            }
        }).start();
    }
}
