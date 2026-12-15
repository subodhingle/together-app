package com.together.app;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import com.bumptech.glide.Glide;
import com.together.app.data.*;
import com.together.app.media.MediaFiles;
import com.together.app.network.Backend;
import com.together.app.network.SyncJob;
import com.together.app.utils.Privacy;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public final class MainActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO = Repository.IO;
    private Repository repo;
    private LinearLayout root, header, content, dock, nav;
    private ScrollView scroll;
    private TextView connection, typing;
    private EditText composer;
    private int cream, paper, pink, plum, lavender, tab;
    private boolean ready, locked, loading, active;
    private String draft = "", filter = "photo", revision = "";
    private byte[] key;
    private Typeface regular, bold;
    private long lastTyping, lastRead;
    private JSONObject info = new JSONObject();
    private List<Event> events = Collections.emptyList();
    private MediaRecorder recorder;
    private MediaPlayer voicePlayer;
    private TextView voiceButton;
    private Event recording;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!active) return;
            refresh();
            main.postDelayed(this, tab == 1 ? 2500 : 7000);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        repo = Repository.open(this);
        tab = state == null ? (getIntent().getBooleanExtra("openChat", false) ? 1 : 0) : state.getInt("page");
        regular = Typeface.createFromAsset(getAssets(), "Nunito-Regular.ttf");
        bold = Typeface.createFromAsset(getAssets(), "Nunito-Bold.ttf");
        locked = !repo.prefs.getString("pin", "").isEmpty();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        palette();
        LinearLayout splash = column();
        splash.setGravity(Gravity.CENTER);
        splash.setBackgroundColor(cream);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.heart);
        mark.setContentDescription("Together heart");
        splash.addView(mark, new LinearLayout.LayoutParams(dp(72), dp(72)));
        splash.addView(label("Together", 35, true));
        setContentView(splash);
        pulse(mark);
        main.postDelayed(() -> {
            if (isDestroyed()) return;
            ready = true;
            render();
            refresh();
        }, 800);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("page", tab);
        super.onSaveInstanceState(state);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent.getBooleanExtra("openChat", false)) {
            tab = 1;
            if (ready) render();
        }
    }

    @Override public void onResume() {
        super.onResume();
        active = true;
        SyncJob.foreground = true;
        main.removeCallbacks(poll);
        main.post(poll);
    }

    @Override public void onPause() {
        active = false;
        SyncJob.foreground = false;
        main.removeCallbacks(poll);
        if (recorder != null) finishVoice(false);
        stopVoicePlayback();
        super.onPause();
    }

    @Override public void onStop() {
        super.onStop();
        if (ready && !repo.prefs.getString("pin", "").isEmpty()) {
            locked = true;
            key = null;
            render();
        }
    }

    private void palette() {
        String choice = repo.prefs.getString("theme", "Auto");
        boolean dark = choice.equals("Dark") || (choice.equals("Auto") &&
                (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
        cream = Color.parseColor(dark ? "#211922" : "#FFF8F0");
        paper = Color.parseColor(dark ? "#312633" : "#FFFDFA");
        pink = Color.parseColor(dark ? "#5C3749" : "#FFDBE1");
        plum = Color.parseColor(dark ? "#FCE6F5" : "#523456");
        lavender = Color.parseColor(dark ? "#473750" : "#EEDDF1");
        getWindow().setStatusBarColor(cream);
        getWindow().setNavigationBarColor(dark ? cream : plum);
        if (Build.VERSION.SDK_INT >= 23) getWindow().getDecorView().setSystemUiVisibility(dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        return background;
    }

    private TextView label(String value, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(plum);
        view.setTypeface(bold ? this.bold : regular);
        return view;
    }

    private LinearLayout column() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    private LinearLayout card(int color) {
        LinearLayout box = column();
        box.setPadding(dp(16), dp(13), dp(16), dp(13));
        box.setBackground(shape(color, 22));
        return box;
    }

    private TextView button(String title, int color, Runnable click) {
        TextView view = label(title, 15, true);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(48));
        view.setPadding(dp(7), dp(6), dp(7), dp(6));
        view.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x286B4E71), shape(color, 18), null));
        view.setOnClickListener(v -> click.run());
        view.setFocusable(true);
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo node) {
                super.onInitializeAccessibilityNodeInfo(host, node);
                node.setClassName(Button.class.getName());
            }
        });
        return view;
    }

    private EditText field(String hint, int type) {
        EditText box = new EditText(this);
        box.setHint(hint);
        box.setInputType(type);
        box.setTextColor(plum);
        box.setHintTextColor(plum);
        box.setTextSize(16);
        box.setPadding(dp(12), dp(8), dp(12), dp(8));
        box.setMinHeight(dp(48));
        box.setBackground(shape(paper, 16));
        return box;
    }

    private void add(LinearLayout parent, View child, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(margin);
        parent.addView(child, params);
    }

    private void cell(LinearLayout row, View child) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMargins(dp(2), 0, dp(2), 0);
        row.addView(child, params);
    }

    private void heading(String title, String subtitle) {
        add(content, label(title, 33, true), 4);
        if (!subtitle.isEmpty()) add(content, label(subtitle, 15, false), 2);
    }

    private void render() {
        palette();
        setContentView(R.layout.activity_main);
        root = findViewById(R.id.root);
        header = findViewById(R.id.header);
        content = findViewById(R.id.content);
        dock = findViewById(R.id.dock);
        nav = findViewById(R.id.nav);
        scroll = findViewById(R.id.scroll);
        root.setBackgroundColor(cream);
        nav.setBackground(shape(paper, 24));
        ImageView heart = new ImageView(this);
        heart.setImageResource(R.drawable.heart);
        heart.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(heart, new LinearLayout.LayoutParams(dp(30), dp(30)));
        TextView brand = label(" Together", 23, true);
        header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        connection = label(Repository.LOCAL_ROOM.equals(repo.room()) ? "Local preview" : "", 12, true);
        header.addView(connection);
        typing = null;
        nav.setVisibility(View.GONE);
        if (locked) { unlock(); return; }
        if (repo.room().isEmpty()) { onboarding(); return; }
        if (repo.backend.enabled()) {
            SyncJob.schedule(this);
            if (Build.VERSION.SDK_INT >= 33 && active && !repo.prefs.contains("notifications")
                    && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                repo.prefs.edit().putBoolean("notifications", false).apply();
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 11);
            }
        }
        nav.setVisibility(View.VISIBLE);
        String[] names = {"Home", "Chat", "Gallery", "Settings"};
        for (int i = 0; i < names.length; i++) {
            int page = i;
            TextView item = button(names[i], i == tab ? pink : paper, () -> {
                hideKeyboard();
                tab = page;
                render();
                refresh();
            });
            item.setSelected(i == tab);
            cell(nav, item);
        }
        pageContent();
        if (tab == 1) chatDock();
    }

    private void pageContent() {
        content.removeAllViews();
        if (tab == 0) home();
        else if (tab == 1) chat();
        else if (tab == 2) gallery();
        else settings();
    }

    private interface Task { void run() throws Exception; }
    private interface Values { void accept(String value); }

    private void work(Task task, Runnable completion) {
        IO.execute(() -> {
            try {
                task.run();
                if (completion != null) main.post(() -> { if (!isDestroyed()) completion.run(); });
            } catch (Exception error) {
                main.post(() -> say(error.getMessage() == null ? "Could not finish" : error.getMessage()));
            }
        });
    }

    private void say(String message) {
        if (!isDestroyed()) Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void ask(String title, String hint, String value, int type, Values result) {
        EditText edit = field(hint, type);
        edit.setText(value);
        LinearLayout panel = card(cream);
        add(panel, edit, 0);
        new AlertDialog.Builder(this).setTitle(title).setView(panel).setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> result.accept(edit.getText().toString().trim())).show();
    }

    private void onboarding() {
        if (!repo.backend.enabled()) {
            heading("A place for two", "Little moments, shared privately.");
            LinearLayout hero = card(pink);
            add(hero, label("♡", 49, true), 0);
            add(hero, label("Keep each other close", 25, true), 4);
            add(hero, label("Share how your day is going, leave a voice note, or send a little love.", 16, false), 6);
            add(content, hero, 20);
            add(content, button("Connect to Supabase", pink, this::configure), 15);
            add(content, button("Try on this phone", lavender, this::enterPreview), 8);
            return;
        }
        if (repo.user().isEmpty()) {
            heading("Welcome, love", "Sign in to share between two phones.");
            EditText email = field("Email address", 33);
            EditText password = field("Password", 129);
            add(content, email, 18);
            add(content, password, 8);
            add(content, button("Sign in", pink, () -> authenticate(email, password, false)), 12);
            add(content, button("Create account", lavender, () -> authenticate(email, password, true)), 8);
            add(content, button("Try on this phone", paper, this::enterPreview), 8);
            add(content, button("Change connection", paper, this::configure), 8);
        } else {
            heading("Find your person", "Start your space or enter your partner’s invite.");
            EditText code = field("Six-digit invite", 2);
            code.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
            add(content, code, 18);
            add(content, button("Join with code", pink, () -> pair(code.getText().toString())), 8);
            add(content, button("Scan a saved QR image", paper, () -> pick("image/*", 3)), 8);
            add(content, button("Create our space", lavender, () -> pair(null)), 8);
            add(content, button("Log out", paper, this::logout), 8);
        }
    }

    private void enterPreview() {
        hideKeyboard();
        work(repo::enterPreview, () -> { render(); refresh(); });
    }

    private void configure() {
        EditText url = field("https://project.supabase.co", 17);
        EditText publicKey = field("Publishable key", 1);
        url.setText(repo.prefs.getString("url", ""));
        publicKey.setText(repo.prefs.getString("key", ""));
        LinearLayout panel = card(cream);
        add(panel, url, 0);
        add(panel, publicKey, 7);
        new AlertDialog.Builder(this).setTitle("Connect to Supabase").setView(panel)
                .setNegativeButton("Cancel", null).setPositiveButton("Save", (d, w) -> {
                    String endpoint = url.getText().toString().trim().replaceAll("/$", "");
                    String token = publicKey.getText().toString().trim();
                    if (!endpoint.matches("https://[a-z0-9-]+\\.supabase\\.co") || !token.startsWith("sb_publishable_")) {
                        say("Enter a Supabase project URL and publishable key");
                        return;
                    }
                    repo.prefs.edit().putString("url", endpoint).putString("key", token).apply();
                    render();
                }).show();
    }

    private void authenticate(EditText email, EditText password, boolean signup) {
        String address = email.getText().toString().trim();
        String pass = password.getText().toString();
        if (!address.contains("@") || pass.length() < 8) { say("Enter an email and a password of 8 or more characters"); return; }
        hideKeyboard();
        LinearLayout form = content;
        setFormEnabled(form, false);
        work(() -> {
            try {
                boolean signedIn = repo.backend.authenticate(address, pass, signup);
                if (signedIn) readRoom(repo.backend.rpc("my_room", new JSONObject()));
                main.post(() -> {
                    if (isDestroyed()) return;
                    if (signedIn) { render(); refresh(); }
                    else say("Check your email, then sign in");
                });
            } catch (Backend.SignupEmailException error) {
                main.post(() -> {
                    if (isDestroyed() || isFinishing() || locked || !repo.user().isEmpty()) return;
                    new AlertDialog.Builder(this).setTitle(error.getMessage())
                            .setMessage("If you have a confirmed account, sign in with your email and password. "
                                    + "For a new account, the project owner can create a confirmed user in Supabase under Authentication → Users.")
                            .setPositiveButton("Back to sign in", null)
                            .setNeutralButton("Try on this phone", (d, w) -> enterPreview()).show();
                });
            } finally {
                main.post(() -> setFormEnabled(form, true));
            }
        }, null);
    }

    private void setFormEnabled(LinearLayout form, boolean enabled) {
        for (int i = 0; i < form.getChildCount(); i++) form.getChildAt(i).setEnabled(enabled);
    }

    private void readRoom(String json) throws Exception {
        Object result = new JSONTokener(json).nextValue();
        if (result instanceof String && ((String) result).matches("[a-f0-9-]{36}")) {
            repo.prefs.edit().putString("room", (String) result).apply();
        }
    }

    private void pair(String code) {
        if (code != null && !Repository.validInvite(code)) { say("Enter the six-digit invite"); return; }
        hideKeyboard();
        work(() -> {
            readRoom(repo.backend.rpc("pair_room", Backend.fields("code", code)));
            if (repo.room().isEmpty()) throw new IllegalStateException("Invite expired, used, or temporarily rate limited");
        }, () -> { render(); refresh(); });
    }

    private void refresh() {
        if (!ready || locked || loading || repo.room().isEmpty() || isDestroyed()) return;
        loading = true;
        IO.execute(() -> {
            List<Event> cached = repo.recent(200);
            String room = repo.room();
            main.post(() -> {
                if (locked || isDestroyed() || !room.equals(repo.room())) return;
                if (events.isEmpty() && !cached.isEmpty()) {
                    events = cached;
                    pageContent();
                }
            });
            JSONObject next = null;
            boolean failed = false;
            try { next = repo.sync(); } catch (Exception error) { failed = true; }
            if (next == null) {
                try { next = new JSONObject(repo.prefs.getString("roomInfo", "{}")); }
                catch (JSONException error) { next = new JSONObject(); }
            } else repo.prefs.edit().putString("roomInfo", next.toString()).apply();
            List<Event> recent = repo.recent(200);
            if (!failed) SyncJob.notifyPartnerUpdates(this, repo, recent);
            JSONObject latest = next;
            boolean offline = failed;
            main.post(() -> {
                loading = false;
                if (locked || isDestroyed() || !room.equals(repo.room())) return;
                long read = Repository.serverTime(latest.optString("read_until"));
                StringBuilder version = new StringBuilder(latest.optString("partner") + latest.optString("anniversary")
                        + latest.optInt("retention_days") + (tab == 1 ? read : 0));
                for (Event event : recent) version.append(event.id).append(event.pending).append(event.created);
                boolean changed = !revision.contentEquals(version);
                boolean animate = changed && !recent.isEmpty() && !events.isEmpty()
                        && !recent.get(0).id.equals(events.get(0).id) && !repo.user().equals(recent.get(0).sender);
                revision = version.toString();
                info = latest;
                events = recent;
                if (changed) {
                    pageContent();
                    if (animate && tab == 1 && content.getChildCount() > 1) {
                        View last = content.getChildAt(content.getChildCount() - 1);
                        last.setAlpha(0);
                        last.setTranslationY(dp(12));
                        last.animate().alpha(1).translationY(0).setDuration(280)
                                .setInterpolator(new android.view.animation.OvershootInterpolator(.7f)).start();
                    }
                }
                connection.setText(offline ? "Sync pending" : Repository.LOCAL_ROOM.equals(repo.room()) ? "Local preview" : "");
                if (typing != null) typing.setText(Repository.serverTime(latest.optString("typing_until")) >
                        System.currentTimeMillis() ? partner() + " is typing…" : "");
                if (active && tab == 1 && !recent.isEmpty() && recent.get(0).created > lastRead) {
                    lastRead = recent.get(0).created;
                    presence(false, true);
                }
            });
        });
    }

    private String partner() { return repo.prefs.getString("pet", "Your person"); }

    private void home() {
        heading("Today, together", new SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(new Date()));
        LinearLayout hero = card(pink);
        String anniversary = info.optString("anniversary", repo.prefs.getString("anniversary", ""));
        long date = Repository.serverTime(anniversary + "T00:00:00");
        Calendar today = Calendar.getInstance();
        String todayDate = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(today.getTime());
        long todayUtc = Repository.serverTime(todayDate + "T00:00:00");
        long days = date == 0 ? -1 : (todayUtc - date) / 86400000L;
        add(hero, label(days < 0 ? "Our little world" : days + (days == 1 ? " day together" : " days together"), 28, true), 0);
        TextView nudge = button("♡  Thinking of you", paper, () -> send("nudge", ""));
        nudge.setOnClickListener(v -> { pulse(v); send("nudge", ""); });
        add(hero, button(anniversary.isEmpty() ? "Set our anniversary" : "Our anniversary · " + anniversary,
                paper, this::anniversary), 6);
        add(hero, nudge, 9);
        add(content, hero, 15);
        if (repo.backend.enabled() && info.isNull("partner")) add(content, button("Invite your partner", lavender, this::invite), 8);
        add(content, label("How’s your day going?", 21, true), 17);
        String[] moods = repo.prefs.getString("moods", "☀️ Woke up|💼 At work|🚗 Heading home|🌙 Good night").split("\\|");
        for (int i = 0; i < moods.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            for (int j = i; j < Math.min(moods.length, i + 2); j++) {
                String mood = moods[j];
                cell(row, button(mood, paper, () -> send("status", mood)));
            }
            add(content, row, 5);
        }
        today.set(Calendar.HOUR_OF_DAY, 0);
        today.set(Calendar.MINUTE, 0);
        today.set(Calendar.SECOND, 0);
        today.set(Calendar.MILLISECOND, 0);
        long midnight = today.getTimeInMillis();
        Event mine = null, theirs = null;
        boolean nudged = false;
        for (Event event : events) {
            if (event.created < midnight) continue;
            boolean own = repo.user().equals(event.sender);
            if ("nudge".equals(event.kind) && !own && !nudged) {
                TextView heart = label("♥  " + partner() + " is thinking of you", 17, true);
                add(content, heart, 13);
                if (System.currentTimeMillis() - event.created < 10000) pulse(heart);
                nudged = true;
            }
            if (!"status".equals(event.kind)) continue;
            if (own && mine == null) mine = event;
            if (!own && theirs == null) theirs = event;
        }
        add(content, label("Our day", 21, true), 17);
        LinearLayout timeline = new LinearLayout(this);
        cell(timeline, status("You", mine, paper));
        cell(timeline, status(partner(), theirs, lavender));
        add(content, timeline, 6);
        for (Event event : events) if (event.created >= midnight && "status".equals(event.kind) && event != mine && event != theirs) {
            add(content, label((repo.user().equals(event.sender) ? "You" : partner()) + " · " + time(event.created)
                    + " · " + event.body, 14, false), 6);
        }
        String[] questions = {"What made you smile today?", "What should we cook together?",
                "Where should we go on our next date?", "What song feels like us?", "What are you looking forward to?",
                "How can I make tomorrow sweeter?", "Which little moment would you relive?"};
        LinearLayout question = card(lavender);
        add(question, label("Question of the day", 13, true), 0);
        add(question, label(questions[(int) (todayUtc / 86400000L % questions.length)], 22, true), 4);
        add(question, button("Answer in chat", paper, () -> ask("Your answer", "Write something", "", 1,
                value -> { if (!value.isEmpty()) { tab = 1; render(); send("answer", value); } })), 8);
        add(content, question, 17);
    }

    private LinearLayout status(String name, Event event, int color) {
        LinearLayout box = card(color);
        add(box, label(name, 15, true), 0);
        add(box, label(event == null ? "No update yet" : event.body, 16, false), 4);
        if (event != null) add(box, label(time(event.created), 12, false), 3);
        return box;
    }

    private String time(long value) {
        return android.text.format.DateFormat.getTimeFormat(this).format(new Date(value));
    }

    private void invite() {
        work(() -> {
            Object code = new JSONTokener(repo.backend.rpc("new_invite", new JSONObject())).nextValue();
            if (!(code instanceof String)) throw new IllegalStateException("Invites are available while waiting for a partner");
            Bitmap qr = MediaFiles.qr((String) code);
            main.post(() -> {
                if (isDestroyed()) return;
                ImageView image = new ImageView(this);
                image.setImageBitmap(qr);
                image.setAdjustViewBounds(true);
                image.setMaxHeight(dp(220));
                image.setContentDescription("Invite QR code " + code);
                new AlertDialog.Builder(this).setTitle("Invite code " + code).setMessage("Expires in 10 minutes.")
                        .setView(image).setPositiveButton("Done", null).show();
            });
        }, null);
    }

    private void saveAndDisplay(Event event) {
        if (!event.room.equals(repo.room())) return;
        repo.save(event);
        List<Event> local = repo.recent(200);
        main.post(() -> {
            if (!ready || isDestroyed() || locked || !event.room.equals(repo.room())) return;
            events = local;
            revision = "";
            pageContent();
        });
    }

    private boolean send(String kind, String body) {
        if (body.length() > 1000) { say("Keep messages under 1,000 characters"); return false; }
        boolean privateText = ("text".equals(kind) || "answer".equals(kind)) && repo.prefs.getBoolean("encrypt", false);
        byte[] current = key;
        if (privateText && current == null) { say("Enter your shared passphrase in Settings"); return false; }
        Event event = repo.draft(kind, body);
        work(() -> {
            if (privateText) event.body = Privacy.seal(body, current);
            else if ("text".equals(kind) || "answer".equals(kind)) event.body = Privacy.plain(body);
            saveAndDisplay(event);
        }, this::refresh);
        return true;
    }

    private void chatDock() {
        typing = label("", 13, false);
        add(dock, typing, 0);
        LinearLayout tools = new LinearLayout(this);
        cell(tools, button("Camera", pink, () -> startActivityForResult(
                new Intent(this, com.together.app.media.CameraActivity.class).putExtra("room", repo.room()), 4)));
        cell(tools, button("Attach", paper, () -> new AlertDialog.Builder(this).setTitle("Share media")
                .setItems(new String[]{"Photo", "Video"}, (dialog, index) -> {
                    if (index == 0) pick("image/*", 1);
                    else pick("video/mp4", 2);
                }).show()));
        cell(tools, button(recorder == null ? "Voice" : "Finish", paper, this::voice));
        cell(tools, button("Stickers", lavender, this::stickers));
        add(dock, tools, 0);
        LinearLayout row = new LinearLayout(this);
        composer = field("Message " + partner(), 1 | 131072);
        composer.setMaxLines(3);
        composer.setFilters(new InputFilter[]{new InputFilter.LengthFilter(1000)});
        composer.setText(draft);
        composer.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                draft = s.toString();
                long now = SystemClock.elapsedRealtime();
                if (s.length() > 0 && now - lastTyping > 3500) {
                    lastTyping = now;
                    presence(true, false);
                }
            }
            @Override public void afterTextChanged(Editable edit) { }
        });
        row.addView(composer, new LinearLayout.LayoutParams(0, -2, 1));
        TextView submit = button("Send", pink, () -> { });
        submit.setOnClickListener(v -> {
            String body = composer.getText().toString().trim();
            if (body.isEmpty() || !send("text", body)) return;
            composer.setText("");
            submit.setText("♥");
            pulse(submit);
            main.postDelayed(() -> submit.setText("Send"), 420);
        });
        row.addView(submit);
        add(dock, row, 5);
    }

    private void presence(boolean writing, boolean seen) {
        if (!repo.backend.enabled()) return;
        IO.execute(() -> {
            try { repo.backend.rpc("presence", Backend.fields("typing", writing, "seen", seen)); }
            catch (Exception ignored) { }
        });
    }

    private void chat() {
        heading("Just us", "A private chat with " + partner());
        long read = Repository.serverTime(info.optString("read_until"));
        Map<String, Set<String>> reactions = new HashMap<>();
        for (Event event : events) {
            if (!"reaction".equals(event.kind)) continue;
            String[] pieces = event.body.split(" ", 2);
            if (pieces.length != 2) continue;
            Set<String> emojis = reactions.get(pieces[0]);
            if (emojis == null) { emojis = new LinkedHashSet<>(); reactions.put(pieces[0], emojis); }
            emojis.add(pieces[1]);
        }
        for (int i = events.size() - 1; i >= 0; i--) {
            Event event = events.get(i);
            if ("status".equals(event.kind) || "reaction".equals(event.kind)) continue;
            boolean mine = repo.user().equals(event.sender);
            LinearLayout bubble = card(mine ? pink : paper);
            if (event.hasMedia()) add(bubble, tile(event), 0);
            else {
                String body = Privacy.open(event.body, key);
                int sticker = "text".equals(event.kind) ? Arrays.asList(STICKERS).indexOf(body) : -1;
                if (sticker >= 0) {
                    ImageView image = stickerImage(sticker);
                    bubble.addView(image, new LinearLayout.LayoutParams(dp(88), dp(88)));
                } else add(bubble, label("nudge".equals(event.kind) ? "♥  Thinking of you" : body, 17, false), 0);
            }
            Set<String> emojis = reactions.get(event.id);
            String receipt = event.pending ? " · Queued" : mine && read >= event.created ? " · Read" : "";
            add(bubble, label(time(event.created) + receipt + (emojis == null ? "" : "   " + TextUtils.join(" ", emojis)),
                    12, false), 4);
            bubble.setOnLongClickListener(v -> {
                pulse(v);
                String[] choices = {"❤️", "😘", "😂"};
                new AlertDialog.Builder(this).setTitle("React to message").setItems(choices,
                        (d, choice) -> send("reaction", event.id + " " + choices[choice])).show();
                return true;
            });
            LinearLayout.LayoutParams margins = new LinearLayout.LayoutParams(-1, -2);
            margins.setMargins(mine ? dp(32) : 0, dp(7), mine ? 0 : dp(32), 0);
            content.addView(bubble, margins);
        }
        if (content.getChildCount() <= 2) add(content, label("Send the first little hello ♡", 17, true), 21);
        scroll.post(() -> scroll.scrollTo(0, content.getHeight()));
    }

    private void pulse(View target) {
        android.animation.ObjectAnimator.ofFloat(target, "scaleX", 1f, 1.12f, 1f).setDuration(320).start();
        android.animation.ObjectAnimator.ofFloat(target, "scaleY", 1f, 1.12f, 1f).setDuration(320).start();
    }

    private static final String[] STICKERS = {"❤️", "😚", "🥰", "💌", "😍", "🫶", "💋", "🌹", "💕", "💖",
            "😘", "😊", "🌙", "☀️", "🧸", "🥺", "🍓", "💞", "✨", "🤗"};
    private static final int[] ART = {R.drawable.noto_2764, R.drawable.noto_1f61a, R.drawable.noto_1f970,
            R.drawable.noto_1f48c, R.drawable.noto_1f60d, R.drawable.noto_1faf6, R.drawable.noto_1f48b,
            R.drawable.noto_1f339, R.drawable.noto_1f495, R.drawable.noto_1f496, R.drawable.noto_1f618,
            R.drawable.noto_1f60a, R.drawable.noto_1f319, R.drawable.noto_2600, R.drawable.noto_1f9f8,
            R.drawable.noto_1f97a, R.drawable.noto_1f353, R.drawable.noto_1f49e, R.drawable.noto_2728, R.drawable.noto_1f917};

    private static final String[] STICKER_NAMES = {"Red heart", "Kiss", "Smiling with hearts", "Love letter",
            "Heart eyes", "Heart hands", "Kiss mark", "Rose", "Two hearts", "Sparkling heart",
            "Blowing a kiss", "Smile", "Moon", "Sun", "Teddy bear", "Pleading face", "Strawberry",
            "Revolving hearts", "Sparkles", "Hug"};

    private ImageView stickerImage(int index) {
        ImageView image = new ImageView(this);
        image.setImageResource(ART[index]);
        image.setContentDescription(STICKER_NAMES[index]);
        return image;
    }

    private void stickers() {
        hideKeyboard();
        ScrollView scrollBox = new ScrollView(this);
        scrollBox.setBackgroundColor(cream);
        LinearLayout grid = column();
        scrollBox.addView(grid);
        AlertDialog picker = new AlertDialog.Builder(this).setTitle("Google Noto stickers").setView(scrollBox)
                .setNegativeButton("Cancel", null).create();
        for (int i = 0; i < STICKERS.length; i += 4) {
            LinearLayout row = new LinearLayout(this);
            grid.addView(row);
            for (int j = i; j < Math.min(i + 4, STICKERS.length); j++) {
                final int index = j;
                ImageView image = stickerImage(index);
                image.setPadding(dp(6), dp(6), dp(6), dp(6));
                image.setFocusable(true);
                image.setOnClickListener(v -> { if (send("text", STICKERS[index])) picker.dismiss(); });
                row.addView(image, new LinearLayout.LayoutParams(0, dp(64), 1));
            }
        }
        picker.show();
    }


    private void gallery() {
        heading("Our gallery", "Little things worth keeping");
        LinearLayout filters = new LinearLayout(this);
        String[] kinds = {"photo", "video", "voice"};
        String[] labels = {"Photos", "Videos", "Voice"};
        for (int i = 0; i < kinds.length; i++) {
            String kind = kinds[i];
            cell(filters, button(labels[i], filter.equals(kind) ? pink : paper, () -> {
                filter = kind;
                pageContent();
            }));
        }
        add(content, filters, 12);
        int count = 0;
        LinearLayout row = null;
        for (Event event : events) {
            if (!filter.equals(event.kind) || count >= 40) continue;
            if (count % 2 == 0) {
                row = new LinearLayout(this);
                add(content, row, 7);
            }
            cell(row, tile(event));
            count++;
        }
        if (count % 2 == 1) cell(row, new View(this));
        if (count == 0) {
            LinearLayout empty = card(lavender);
            add(empty, label("Nothing here yet", 22, true), 0);
            add(empty, label("Photos, videos and voice notes shared in chat appear here.", 15, false), 5);
            add(content, empty, 16);
        }
    }

    private View tile(Event event) {
        File file = repo.file(event);
        if ("voice".equals(event.kind)) {
            TextView voice = button("▶  Voice note", lavender, () -> { });
            voice.setOnClickListener(v -> playVoice(event, voice));
            return voice;
        }
        String title = event.kind.equals("photo") ? "Open photo" : event.kind.equals("video") ? "Play video" : "▶  Voice note";
        TextView open = button(title, lavender, () -> openMedia(event));
        if (!file.isFile()) return open;
        LinearLayout tile = column();
        ImageView image = new ImageView(this);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        tile.addView(image, new LinearLayout.LayoutParams(-1, dp(115)));
        if (event.kind.equals("photo")) {
            Glide.with(this).load(file).override(dp(180), dp(115)).centerCrop()
                    .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.NONE).into(image);
        } else {
            IO.execute(() -> {
                Bitmap preview = MediaFiles.thumbnail(file);
                main.post(() -> { if (!isDestroyed() && preview != null) image.setImageBitmap(preview); });
            });
        }
        add(tile, open, 2);
        return tile;
    }

    private void playVoice(Event event, TextView button) {
        boolean same = voiceButton == button;
        stopVoicePlayback();
        if (same) return;
        voiceButton = button;
        button.setText("Loading voice…");
        File file = repo.file(event);
        work(() -> {
            try {
                if (!file.isFile()) repo.backend.download(event, file);
            } catch (Exception error) {
                main.post(() -> { if (voiceButton == button) stopVoicePlayback(); });
                throw error;
            }
        }, () -> {
            if (!active || locked || voiceButton != button) return;
            MediaPlayer player = new MediaPlayer();
            voicePlayer = player;
            try {
                player.setDataSource(file.getPath());
                player.setOnPreparedListener(p -> {
                    if (voicePlayer != p) return;
                    button.setText("■  Stop voice note");
                    p.start();
                });
                player.setOnCompletionListener(p -> stopVoicePlayback());
                player.setOnErrorListener((p, what, extra) -> {
                    stopVoicePlayback();
                    say("Voice note could not play");
                    return true;
                });
                player.prepareAsync();
            } catch (Exception error) {
                stopVoicePlayback();
                say("Voice note could not play");
            }
        });
    }

    private void stopVoicePlayback() {
        if (voicePlayer != null) {
            voicePlayer.release();
            voicePlayer = null;
        }
        if (voiceButton != null) {
            voiceButton.setText("▶  Voice note");
            voiceButton = null;
        }
    }

    private void openMedia(Event event) {
        File file = repo.file(event);
        work(() -> { if (!file.isFile()) repo.backend.download(event, file); }, () -> {
            if (locked || !active) return;
            Dialog dialog = new Dialog(this, android.R.style.Theme_Material_NoActionBar);
            LinearLayout page = column();
            page.setBackgroundColor(cream);
            if (event.kind.equals("photo")) {
                ImageView image = new ImageView(this);
                image.setContentDescription("Shared photo");
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                page.addView(image, new LinearLayout.LayoutParams(-1, 0, 1));
                Glide.with(this).load(file).diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.NONE).into(image);
            } else {
                VideoView player = new VideoView(this);
                if (event.kind.equals("voice")) add(page, label("Voice note", 24, true), 16);
                page.addView(player, new LinearLayout.LayoutParams(-1, 0, 1));
                MediaController controls = new MediaController(this);
                controls.setAnchorView(player);
                player.setMediaController(controls);
                player.setVideoPath(file.getPath());
                dialog.setOnDismissListener(d -> player.stopPlayback());
                player.setOnPreparedListener(p -> { player.start(); controls.show(3000); });
            }
            add(page, button("Close", pink, dialog::dismiss), 2);
            dialog.setContentView(page);
            dialog.show();
        });
    }

    private void pick(String type, int code) {
        Intent request = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType(type).addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(request, code); }
        catch (ActivityNotFoundException error) { say("No file picker is installed"); }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == 4 && result == RESULT_OK && data != null && data.hasExtra("file")) {
            say("Preparing photo…");
            File capture = new File(new File(getCacheDir(), "camera"), data.getStringExtra("file"));
            if (repo.room().isEmpty() || !repo.room().equals(data.getStringExtra("room"))) { capture.delete(); return; }
            Event event = repo.draft("photo", "");
            work(() -> {
                MediaFiles.saveCapture(this, capture, repo.file(event), data.getIntExtra("filter", 0));
                saveAndDisplay(event);
            }, this::refresh);
            return;
        }
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == 3) {
            work(() -> {
                String decoded = MediaFiles.scan(this, uri);
                main.post(() -> { if (!locked && !isDestroyed()) pair(decoded); });
            }, null);
        } else if ((request == 1 || request == 2) && !repo.room().isEmpty()) {
            Event event = repo.draft(request == 1 ? "photo" : "video", "");
            work(() -> {
                MediaFiles.prepare(this, uri, repo.file(event), request == 2);
                saveAndDisplay(event);
            }, this::refresh);
        }
    }

    private void voice() {
        if (recorder != null) { finishVoice(true); return; }
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 10);
            return;
        }
        try {
            recording = repo.draft("voice", "");
            recorder = MediaFiles.recorder(repo.file(recording), (r, what, extra) -> {
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED && recorder == r) finishVoice(true);
            });
            say("Recording · tap Finish to send");
            render();
        } catch (Exception error) { say("Microphone unavailable"); }
    }

    private void finishVoice(boolean save) {
        Event event = recording;
        try { recorder.stop(); }
        catch (RuntimeException error) { save = false; }
        finally { recorder.release(); recorder = null; recording = null; }
        if (save) work(() -> repo.save(event), this::refresh);
        else repo.file(event).delete();
        if (active) render();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == 10 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED && active && !locked) voice();
        if (request == 11 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            repo.prefs.edit().putBoolean("notifications", true).apply();
            if (ready) render();
        }
    }

    private void notificationSettings() {
        Intent settings = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()));
        if (Build.VERSION.SDK_INT >= 26) {
            settings = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
        }
        try { startActivity(settings); }
        catch (ActivityNotFoundException error) { say("Open Android settings for Together"); }
    }

    private View testNotificationButton() {
        return button("Test notification", lavender, () -> {
            if (!SyncJob.showAlert(this, true)) notificationSettings();
        });
    }

    private void settings() {
        heading("Our space", "Make Together feel like yours.");
        add(content, button("Partner name · " + partner(), paper, () -> ask("Partner name", "Pet name",
                partner(), 1, value -> {
                    if (value.isEmpty() || value.length() > 32) { say("Use 1 to 32 characters"); return; }
                    repo.prefs.edit().putString("pet", value).apply();
                    render();
                })), 13);
        add(content, button("Quick status chips", paper, () -> ask("Quick status chips", "Separate chips with |",
                repo.prefs.getString("moods", "☀️ Woke up|💼 At work|🚗 Heading home|🌙 Good night"), 1, value -> {
                    if (value.isEmpty() || value.length() > 160 || value.split("\\|").length > 8 || value.startsWith("|")
                            || value.contains("||")) { say("Enter up to eight short chips separated with |"); return; }
                    repo.prefs.edit().putString("moods", value).apply();
                })), 6);
        add(content, button("Anniversary", paper, this::anniversary), 6);
        add(content, button("Appearance · " + repo.prefs.getString("theme", "Auto"), lavender, () -> {
            String[] themes = {"Auto", "Light", "Dark"};
            new AlertDialog.Builder(this).setTitle("Appearance").setItems(themes, (d, i) -> {
                repo.prefs.edit().putString("theme", themes[i]).apply();
                render();
            }).show();
        }), 6);
        add(content, button(repo.prefs.getString("pin", "").isEmpty() ? "Set app PIN" : "Remove app PIN",
                paper, this::pin), 6);
        if (repo.backend.enabled()) {
            add(content, label(info.isNull("partner") ? "Waiting for your partner" : "Paired", 15, true), 12);
            if (info.isNull("partner")) add(content, button("Invite your partner", pink, this::invite), 6);
            add(content, button("Encrypted text", lavender, this::encryption), 6);
            boolean alerts = repo.prefs.getBoolean("notifications", true);
            add(content, button("Partner notifications · " + (alerts ? "On" : "Off"), paper, () -> {
                if (!alerts && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 11);
                } else {
                    repo.prefs.edit().putBoolean("notifications", !alerts).apply();
                    if (alerts) SyncJob.clearAlert(this);
                    render();
                }
            }), 6);
            if (alerts) add(content, testNotificationButton(), 6);
            else add(content, button("Android notification settings", paper, this::notificationSettings), 6);
            add(content, button("Media retention · " + info.optInt("retention_days", 90) + " days", paper,
                    () -> ask("Media retention", "7 to 365 days", String.valueOf(info.optInt("retention_days", 90)), 2, raw -> {
                        try {
                            int days = Integer.parseInt(raw);
                            if (days < 7 || days > 365) throw new NumberFormatException();
                            saveSettings(info.optString("anniversary", formatted(Calendar.getInstance())), days);
                        } catch (NumberFormatException error) { say("Enter a number from 7 to 365"); }
                    })), 6);
        }
        if (!repo.backend.enabled()) add(content, testNotificationButton(), 6);
        add(content, button(repo.backend.enabled() ? "Log out" : "Exit preview", paper, this::logout), 16);
    }

    private String formatted(Calendar day) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(day.getTime());
    }

    private void anniversary() {
        Calendar today = Calendar.getInstance();
        DatePickerDialog picker = new DatePickerDialog(this, (v, year, month, date) -> {
            today.set(year, month, date);
            saveSettings(formatted(today), info.optInt("retention_days", 90));
        }, today.get(Calendar.YEAR), today.get(Calendar.MONTH), today.get(Calendar.DAY_OF_MONTH));
        picker.getDatePicker().setMaxDate(System.currentTimeMillis());
        picker.show();
    }

    private void saveSettings(String date, int days) {
        if (!repo.backend.enabled()) {
            repo.prefs.edit().putString("anniversary", date).apply();
            render();
            return;
        }
        work(() -> repo.backend.rpc("room_settings", Backend.fields("day", date, "days", days)), this::refresh);
    }

    private void encryption() {
        String[] options = {"Enter shared passphrase", "Turn off for new messages"};
        new AlertDialog.Builder(this).setTitle("Encrypted text").setItems(options, (d, i) -> {
            if (i == 1) {
                repo.prefs.edit().putBoolean("encrypt", false).apply();
                say("Encryption turned off for new messages");
                return;
            }
            ask("Shared passphrase", "Same on both phones, 20+ characters", "", 129, value -> {
                if (value.length() < 20) { say("Use at least 20 characters"); return; }
                String room = repo.room();
                work(() -> {
                    byte[] derived = Privacy.roomKey(value, room);
                    main.post(() -> {
                        if (locked || isDestroyed() || !room.equals(repo.room())) return;
                        key = derived;
                        repo.prefs.edit().putBoolean("encrypt", true).apply();
                        say("Encrypted text ready");
                    });
                }, null);
            });
        }).show();
    }

    private void pin() {
        String current = repo.prefs.getString("pin", "");
        ask(current.isEmpty() ? "Set app PIN" : "Remove app PIN", "6 to 12 digits", "", 18, value -> {
            if (!value.matches("[0-9]{6,12}")) { say("Use 6 to 12 digits"); return; }
            work(() -> {
                if (!current.isEmpty() && !Privacy.checkPin(value, current)) throw new IllegalArgumentException("Incorrect PIN");
                repo.prefs.edit().putString("pin", current.isEmpty() ? Privacy.savePin(value) : "").apply();
            }, this::render);
        });
    }

    private void unlock() {
        heading("Welcome back", "Enter your PIN to open Together.");
        EditText pin = field("App PIN", 18);
        add(content, pin, 17);
        add(content, button("Unlock", pink, () -> {
            String value = pin.getText().toString();
            if (!value.matches("[0-9]{6,12}")) { say("Enter your app PIN"); return; }
            work(() -> {
                if (System.currentTimeMillis() < repo.prefs.getLong("tryAfter", 0)) throw new IllegalStateException("Wait a few seconds");
                if (!Privacy.checkPin(value, repo.prefs.getString("pin", ""))) {
                    repo.prefs.edit().putLong("tryAfter", System.currentTimeMillis() + 4000).apply();
                    throw new IllegalArgumentException("Incorrect PIN");
                }
                repo.prefs.edit().remove("tryAfter").apply();
            }, () -> { hideKeyboard(); locked = false; render(); refresh(); });
        }), 8);
    }

    private void logout() {
        boolean preview = Repository.LOCAL_ROOM.equals(repo.room());
        new AlertDialog.Builder(this).setTitle(preview ? "Exit preview?" : "Log out?")
                .setMessage(preview ? "This clears your preview messages and media from this phone."
                        : "This clears cached content and unsent items from this phone.")
                .setNegativeButton("Cancel", null).setPositiveButton("Continue", (d, w) -> work(repo::clear, () -> {
                    SyncJob.cancel(this);
                    events = Collections.emptyList();
                    revision = "";
                    draft = "";
                    key = null;
                    info = new JSONObject();
                    lastRead = 0;
                    tab = 0;
                    render();
                })).show();
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus != null) ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(focus.getWindowToken(), 0);
    }
}

