package com.romg;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.URLEncoder;
import java.util.*;

public class Main extends Activity {
    private static final List<String> CONSOLES = Arrays.asList("nes", "snes", "gba", "gbc", "genesis", "gamegear", "atari", "sms");
    private final List<String[]> games = new ArrayList<String[]>(); // console, nom, chemin
    private ArrayAdapter<String> adapter;
    private Certs certs;

    public void onCreate(Bundle b) {
        super.onCreate(b);
        ListView list = new ListView(this);
        adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1);
        list.setAdapter(adapter);
        list.setTextFilterEnabled(true);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> a, View v, int pos, long id) {
                String label = (String) a.getItemAtPosition(pos);
                for (String[] g : games)
                    if (label(g).equals(label)) { new Task(g).execute(); return; }
            }
        });
        setContentView(list);
        if (repo().length() == 0) settings(); else new Task(null).execute();
    }

    public boolean onCreateOptionsMenu(Menu m) {
        m.add(0, 1, 0, "Dépôt GitHub");
        m.add(0, 2, 0, "Actualiser");
        return true;
    }

    public boolean onOptionsItemSelected(MenuItem i) {
        if (i.getItemId() == 1) settings(); else new Task(null).execute();
        return true;
    }

    private String repo() { return getPreferences(0).getString("repo", ""); }

    private void settings() {
        final EditText e = new EditText(this);
        e.setSingleLine();
        e.setText(repo());
        new AlertDialog.Builder(this).setTitle("utilisateur/dépôt[/branche]").setView(e)
            .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    getPreferences(0).edit().putString("repo", e.getText().toString().trim()).commit();
                    new Task(null).execute();
                }
            }).show();
    }

    private static String label(String[] g) { return g[1] + " [" + g[0] + "]"; }

    private static String encode(String path) throws UnsupportedEncodingException {
        StringBuilder s = new StringBuilder();
        for (String part : path.split("/"))
            s.append('/').append(URLEncoder.encode(part, "UTF-8").replace("+", "%20"));
        return s.toString();
    }

    private void fetch(String file, OutputStream out, Https.Progress p) throws Exception {
        String[] r = repo().split("/");
        if (r.length < 2) throw new IOException("Dépôt attendu : utilisateur/dépôt");
        String branch = r.length > 2 ? r[2] : "main";
        if (certs == null) certs = new Certs(getAssets().open("cacert.pem"));
        Https.get(certs, "raw.githubusercontent.com", encode(r[0] + "/" + r[1] + "/" + branch + "/" + file), out, p);
    }

    /** game == null : charge liste.txt ; sinon télécharge le jeu. */
    private class Task extends AsyncTask<Void, Integer, String> {
        private final String[] game;
        private final List<String[]> found = new ArrayList<String[]>();
        private ProgressDialog dialog;
        Task(String[] game) { this.game = game; }

        protected void onPreExecute() {
            dialog = new ProgressDialog(Main.this);
            dialog.setMessage(game == null ? "Lecture de la liste…" : game[1]);
            dialog.setCancelable(false);
            dialog.show();
        }

        protected String doInBackground(Void... v) {
            File part = null;
            try {
                if (game == null) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    fetch("liste.txt", out, null);
                    for (String l : out.toString("UTF-8").split("\n")) {
                        String[] f = l.trim().split("\\|");
                        if (f.length == 3 && CONSOLES.contains(f[0])) found.add(f);
                    }
                    return null;
                }
                File dir = new File(Environment.getExternalStorageDirectory(), "roms/" + game[0]);
                dir.mkdirs();
                File dest = new File(dir, new File(game[2]).getName());
                part = new File(dir, dest.getName() + ".part");
                OutputStream out = new FileOutputStream(part);
                try {
                    fetch(game[2], out, new Https.Progress() {
                        int last;
                        public void at(long done, long total) {
                            int pc = (int) (done * 100 / total);
                            if (pc != last) publishProgress(last = pc);
                        }
                    });
                } finally { out.close(); }
                if (!part.renameTo(dest)) throw new IOException("Écriture impossible");
                return "Enregistré : " + dest;
            } catch (Exception e) {
                if (part != null) part.delete();
                return "Erreur : " + e.getMessage();
            }
        }

        protected void onProgressUpdate(Integer... p) { dialog.setMessage(game[1] + " : " + p[0] + " %"); }

        protected void onPostExecute(String msg) {
            dialog.dismiss();
            if (game == null && msg == null) {
                games.clear();
                games.addAll(found);
                adapter.clear();
                for (String[] g : games) adapter.add(label(g));
            }
            if (msg != null) Toast.makeText(Main.this, msg, Toast.LENGTH_LONG).show();
        }
    }
}
