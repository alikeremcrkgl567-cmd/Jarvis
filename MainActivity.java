package com.jarvis.app;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.InputType;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    static final String PREFS = "jarvis";
    EditText keyBox, contactsBox;
    TextView status;

    TextView txt(String t, int sp, String color) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(Color.parseColor(color));
        v.setPadding(0, 12, 0, 12);
        return v;
    }

    Button btn(String t) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextColor(Color.parseColor("#38E0FF"));
        b.setBackgroundColor(Color.parseColor("#0D1F2D"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 14, 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        final SharedPreferences p = getSharedPreferences(PREFS, 0);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(40, 80, 40, 60);
        root.setBackgroundColor(Color.parseColor("#03080F"));
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.parseColor("#03080F"));
        sv.addView(root);

        root.addView(txt("J.A.R.V.I.S.", 28, "#38E0FF"));
        status = txt("Hazır. Önce izinleri ver, sonra Başlat'a bas. 'Hey Jarvis' de.", 14, "#9FD8E8");
        root.addView(status);

        keyBox = new EditText(this);
        keyBox.setHint("Gemini API anahtarı");
        keyBox.setHintTextColor(Color.parseColor("#557788"));
        keyBox.setTextColor(Color.WHITE);
        keyBox.setSingleLine(true);
        keyBox.setText(p.getString("key", ""));
        root.addView(keyBox);

        contactsBox = new EditText(this);
        contactsBox.setHint("Kişiler: her satıra ad=numara\nörn: baba=05551234567");
        contactsBox.setHintTextColor(Color.parseColor("#557788"));
        contactsBox.setTextColor(Color.WHITE);
        contactsBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        contactsBox.setMinLines(3);
        contactsBox.setGravity(Gravity.TOP);
        contactsBox.setText(p.getString("contacts", ""));
        root.addView(contactsBox);

        Button perms = btn("1) İzinleri ver (mikrofon, arama, bildirim)");
        perms.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                List<String> need = new ArrayList<String>();
                need.add(Manifest.permission.RECORD_AUDIO);
                need.add(Manifest.permission.CALL_PHONE);
                if (Build.VERSION.SDK_INT >= 33) need.add(Manifest.permission.POST_NOTIFICATIONS);
                requestPermissions(need.toArray(new String[0]), 1);
            }
        });
        root.addView(perms);

        Button overlay = btn("2) Diğer uygulamaların üstünde göster iznini ver");
        overlay.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
            }
        });
        root.addView(overlay);

        Button battery = btn("3) Pil kısıtlamasını kaldır (servis kapanmasın)");
        battery.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                }
            }
        });
        root.addView(battery);

        Button start = btn("4) Başlat: hep dinle");
        start.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                p.edit().putString("key", keyBox.getText().toString().replaceAll("\\s+", ""))
                        .putString("contacts", contactsBox.getText().toString()).apply();
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    status.setText("Önce 1. adımdaki izinleri ver.");
                    return;
                }
                if (!Settings.canDrawOverlays(MainActivity.this)) {
                    status.setText("Önce 2. adımdaki 'üstünde göster' iznini ver.");
                    return;
                }
                if (p.getString("key", "").length() < 10) {
                    status.setText("Gemini API anahtarını yaz.");
                    return;
                }
                Intent i = new Intent(MainActivity.this, JarvisService.class);
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
                status.setText("Dinliyorum. Başka uygulamaya geçip 'Hey Jarvis' diyebilirsin.");
            }
        });
        root.addView(start);

        Button stop = btn("Durdur");
        stop.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                stopService(new Intent(MainActivity.this, JarvisService.class));
                status.setText("Durdu.");
            }
        });
        root.addView(stop);

        setContentView(sv);
    }

    // ---------------------------------------------------------------- reaktör çizimi
    public static class Reactor extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        float a = 0;
        String text = "";
        final ValueAnimator va = ValueAnimator.ofFloat(0f, 360f);

        public Reactor(Context c) {
            super(c);
            va.setDuration(7000);
            va.setRepeatCount(ValueAnimator.INFINITE);
            va.setInterpolator(new LinearInterpolator());
            va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                public void onAnimationUpdate(ValueAnimator an) {
                    a = (Float) an.getAnimatedValue();
                    invalidate();
                }
            });
        }

        void start() { va.start(); }

        void stop() { va.cancel(); }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            float d = getResources().getDisplayMetrics().density;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, 0, 0, h, 0x0003080F, 0xEE03080F, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            float cx = w / 2f, cy = h - 150 * d, R = 105 * d;
            int cyan = Color.parseColor("#38E0FF");
            p.setStyle(Paint.Style.STROKE);
            p.setColor(cyan);
            p.setStrokeWidth(2 * d);
            p.setPathEffect(new DashPathEffect(new float[]{3 * d, 10 * d}, 0));
            c.save();
            c.rotate(a, cx, cy);
            c.drawCircle(cx, cy, R, p);
            c.restore();
            p.setPathEffect(null);
            p.setStrokeWidth(9 * d);
            RectF r2 = new RectF(cx - R * 0.82f, cy - R * 0.82f, cx + R * 0.82f, cy + R * 0.82f);
            c.save();
            c.rotate(-a * 1.6f, cx, cy);
            c.drawArc(r2, 10, 80, false, p);
            c.drawArc(r2, 130, 50, false, p);
            c.drawArc(r2, 215, 80, false, p);
            c.restore();
            p.setStrokeWidth(2 * d);
            c.drawCircle(cx, cy, R * 0.55f, p);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(cx, cy, R * 0.4f, new int[]{Color.WHITE, cyan, 0x0038E0FF}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, R * 0.4f, p);
            p.setShader(null);

            tp.setColor(Color.parseColor("#D9F6FF"));
            tp.setTextSize(17 * d);
            tp.setTextAlign(Paint.Align.CENTER);
            String s = text == null ? "" : text;
            int maxW = (int) (w - 48 * d);
            List<String> lines = new ArrayList<String>();
            String cur = "";
            for (String wd : s.split(" ")) {
                String t = cur.isEmpty() ? wd : cur + " " + wd;
                if (tp.measureText(t) > maxW && !cur.isEmpty()) {
                    lines.add(cur);
                    cur = wd;
                } else {
                    cur = t;
                }
            }
            if (!cur.isEmpty()) lines.add(cur);
            int from = Math.max(0, lines.size() - 3);
            float y = cy - R - 36 * d - (lines.size() - from - 1) * 22 * d;
            for (int i = from; i < lines.size(); i++) {
                c.drawText(lines.get(i), cx, y, tp);
                y += 22 * d;
            }
        }
    }

    // ---------------------------------------------------------------- arka plan servisi
    public static class JarvisService extends Service {
        static final Locale TR = new Locale("tr", "TR");
        static final String SYS = "Sen JARVIS'sin: zarif, sakin, hafif esprili bir yapay zekâ asistanısın. Kullanıcıya 'efendim' diye hitap et. Türkçe konuş. Cevabın sesli okunacak: en fazla 2 kısa cümle, markdown ve emoji kullanma. Bilmediğini uydurma.";

        final Handler h = new Handler(Looper.getMainLooper());
        SpeechRecognizer sr;
        TextToSpeech tts;
        boolean ttsReady = false, running = false, speaking = false, busy = false;
        long armedUntil = 0;
        Reactor overlay;
        WindowManager wm;
        PowerManager.WakeLock wl;
        String key = "";
        final Map<String, String> contacts = new HashMap<String, String>();
        final List<String[]> hist = new ArrayList<String[]>();
        final Runnable hideRun = new Runnable() {
            public void run() { hideOverlay(); }
        };

        @Override
        public IBinder onBind(Intent i) { return null; }

        @Override
        public void onCreate() {
            super.onCreate();
            wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            NotificationChannel ch = new NotificationChannel("jarvis", "Jarvis", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
            Notification n = new Notification.Builder(this, "jarvis")
                    .setContentTitle("Jarvis dinliyor")
                    .setContentText("'Hey Jarvis' de")
                    .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                    .build();
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } else {
                startForeground(1, n);
            }
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jarvis:listen");
            wl.acquire();
            tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
                public void onInit(int st) {
                    if (st == TextToSpeech.SUCCESS) {
                        tts.setLanguage(TR);
                        tts.setPitch(0.75f);
                        tts.setSpeechRate(1.0f);
                        ttsReady = true;
                    }
                }
            });
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                public void onStart(String id) { speaking = true; }

                public void onDone(String id) { spoken(); }

                public void onError(String id) { spoken(); }
            });
        }

        void spoken() {
            h.post(new Runnable() {
                public void run() {
                    speaking = false;
                    h.removeCallbacks(hideRun);
                    h.postDelayed(hideRun, 2500);
                    listenSoon();
                }
            });
        }

        @Override
        public int onStartCommand(Intent i, int flags, int id) {
            SharedPreferences p = getSharedPreferences(PREFS, 0);
            key = p.getString("key", "");
            contacts.clear();
            for (String line : p.getString("contacts", "").split("\n")) {
                int e = line.indexOf('=');
                if (e > 0) contacts.put(line.substring(0, e).trim().toLowerCase(TR), line.substring(e + 1).trim());
            }
            running = true;
            listenSoon();
            return START_STICKY;
        }

        @Override
        public void onDestroy() {
            running = false;
            h.removeCallbacksAndMessages(null);
            try { if (sr != null) sr.destroy(); } catch (Exception e) { }
            sr = null;
            if (tts != null) { tts.stop(); tts.shutdown(); }
            hideOverlay();
            if (wl != null && wl.isHeld()) wl.release();
            super.onDestroy();
        }

        // ---- dinleme döngüsü
        void listenSoon() { h.postDelayed(new Runnable() { public void run() { startListening(); } }, 450); }

        void resetSr() {
            try { if (sr != null) sr.destroy(); } catch (Exception e) { }
            sr = null;
        }

        void startListening() {
            if (!running || speaking || busy) return;
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                Toast.makeText(this, "Bu telefonda ses tanıma servisi yok", Toast.LENGTH_LONG).show();
                return;
            }
            if (sr == null) {
                sr = SpeechRecognizer.createSpeechRecognizer(this);
                sr.setRecognitionListener(new RecognitionListener() {
                    public void onReadyForSpeech(Bundle b) { }

                    public void onBeginningOfSpeech() { }

                    public void onRmsChanged(float v) { }

                    public void onBufferReceived(byte[] b) { }

                    public void onEndOfSpeech() { }

                    public void onPartialResults(Bundle b) { }

                    public void onEvent(int t, Bundle b) { }

                    public void onError(int e) {
                        if (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || e == SpeechRecognizer.ERROR_CLIENT) resetSr();
                        if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                            Toast.makeText(JarvisService.this, "Mikrofon izni yok", Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (running && !speaking && !busy) {
                            h.postDelayed(new Runnable() { public void run() { startListening(); } },
                                    e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ? 300 : 1500);
                        }
                    }

                    public void onResults(Bundle b) {
                        ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                        if (r != null && !r.isEmpty()) hear(r.get(0)); else listenSoon();
                    }
                });
            }
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR");
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
            i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1300L);
            try { sr.startListening(i); } catch (Exception e) { resetSr(); listenSoon(); }
        }

        // ---- uyandırma kelimesi
        void hear(String text) {
            String lower = text.toLowerCase(TR);
            Matcher m = Pattern.compile("[jcçh]arv[iı]s").matcher(lower);
            if (m.find()) {
                String cmd = lower.substring(m.end()).replaceAll("^[\\s,.!?]+", "").trim();
                if (cmd.length() > 1) {
                    armedUntil = 0;
                    run(cmd);
                } else {
                    armedUntil = System.currentTimeMillis() + 8000;
                    say("Dinliyorum efendim.");
                }
            } else if (System.currentTimeMillis() < armedUntil) {
                armedUntil = 0;
                run(lower);
            } else {
                listenSoon();
            }
        }

        // ---- komutlar
        String strip(String s) { return s.replaceAll("['’ ]*(yı|yi|yu|yü|ı|i|u|ü|a|e)$", "").trim(); }

        void run(String cmd) {
            showOverlay("…");
            try {
                if (cmd.matches(".*\\bara(r mısın)?$")) {
                    String name = cmd.replaceAll("\\bara(r mısın)?$", "").trim();
                    String no = null;
                    for (Map.Entry<String, String> e : contacts.entrySet()) {
                        if (name.contains(e.getKey()) || strip(name).equals(e.getKey())) { no = e.getValue(); break; }
                    }
                    if (no == null) { say("Rehberimde " + name + " yok efendim. Kişileri uygulamadan ekle."); return; }
                    Intent c;
                    if (checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED)
                        c = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + no));
                    else
                        c = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + no));
                    c.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(c);
                    say("Aranıyor efendim.");
                    return;
                }
                if (cmd.contains("youtube") && (cmd.contains(" aç") || cmd.contains(" ara"))) {
                    String q = cmd.replace("youtube'da", "").replace("youtube", "").replace("aç", "").replace("ara", "").trim();
                    Intent v = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(q)));
                    v.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(v);
                    say("YouTube'dan açılıyor efendim.");
                    return;
                }
                if (cmd.contains("alarm")) {
                    Matcher t = Pattern.compile("(\\d{1,2})[:. ]?(\\d{2})?").matcher(cmd);
                    if (t.find()) {
                        int hh = Integer.parseInt(t.group(1)), mm = t.group(2) == null ? 0 : Integer.parseInt(t.group(2));
                        Intent a = new Intent(AlarmClock.ACTION_SET_ALARM)
                                .putExtra(AlarmClock.EXTRA_HOUR, hh)
                                .putExtra(AlarmClock.EXTRA_MINUTES, mm)
                                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(a);
                        say("Alarm " + hh + " " + (mm == 0 ? "" : mm) + " için kuruldu efendim.");
                        return;
                    }
                }
                if (cmd.matches(".*\\baç(ar mısın)?$")) {
                    String name = cmd.replaceAll("\\baç(ar mısın)?$", "").trim();
                    if (openApp(name) || openApp(strip(name))) { say("Açılıyor efendim."); return; }
                    say(name + " uygulamasını bulamadım efendim.");
                    return;
                }
            } catch (Exception e) {
                say("Bunu yapamadım efendim.");
                return;
            }
            askGemini(cmd);
        }

        boolean openApp(String name) {
            if (name.length() < 2) return false;
            PackageManager pm = getPackageManager();
            Intent m = new Intent(Intent.ACTION_MAIN);
            m.addCategory(Intent.CATEGORY_LAUNCHER);
            String best = null;
            for (ResolveInfo r : pm.queryIntentActivities(m, 0)) {
                String lb = r.loadLabel(pm).toString().toLowerCase(TR);
                if (lb.equals(name)) { best = r.activityInfo.packageName; break; }
                if (best == null && lb.length() > 2 && (lb.contains(name) || name.contains(lb))) best = r.activityInfo.packageName;
            }
            if (best == null) return false;
            Intent l = pm.getLaunchIntentForPackage(best);
            if (l == null) return false;
            l.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(l);
            return true;
        }

        // ---- Gemini
        void askGemini(final String q) {
            busy = true;
            hist.add(new String[]{"user", q});
            while (hist.size() > 8) hist.remove(0);
            new Thread(new Runnable() {
                public void run() {
                    String out;
                    try {
                        out = gem();
                        hist.add(new String[]{"model", out});
                    } catch (Exception e) {
                        hist.remove(hist.size() - 1);
                        String m = String.valueOf(e.getMessage());
                        out = "Bir hata oldu efendim. " + (m.length() > 120 ? m.substring(0, 120) : m);
                    }
                    final String fin = out;
                    h.post(new Runnable() {
                        public void run() { busy = false; say(fin); }
                    });
                }
            }).start();
        }

        String read(InputStream is) throws Exception {
            if (is == null) return "";
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String ln;
            while ((ln = br.readLine()) != null) sb.append(ln);
            return sb.toString();
        }

        String errMsg(String resp) {
            try { return new JSONObject(resp).getJSONObject("error").getString("message"); } catch (Exception e) { return resp; }
        }

        String gem() throws Exception {
            String[] models = {"gemini-flash-lite-latest", "gemini-flash-latest", "gemini-2.5-flash-lite", "gemini-2.5-flash"};
            JSONArray contents = new JSONArray();
            for (String[] m : hist) {
                contents.put(new JSONObject().put("role", m[0]).put("parts", new JSONArray().put(new JSONObject().put("text", m[1]))));
            }
            Exception last = null;
            for (String model : models) {
                for (int k = 0; k < 3; k++) {
                    JSONObject gc = new JSONObject().put("maxOutputTokens", 512);
                    if (k == 0) gc.put("thinkingConfig", new JSONObject().put("thinkingLevel", "minimal"));
                    if (k == 1) gc.put("thinkingConfig", new JSONObject().put("thinkingBudget", 0));
                    JSONObject body = new JSONObject()
                            .put("contents", contents)
                            .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", SYS))))
                            .put("generationConfig", gc);
                    HttpURLConnection u = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent").openConnection();
                    u.setRequestMethod("POST");
                    u.setConnectTimeout(10000);
                    u.setReadTimeout(30000);
                    u.setDoOutput(true);
                    u.setRequestProperty("Content-Type", "application/json");
                    u.setRequestProperty("x-goog-api-key", key);
                    OutputStream os = u.getOutputStream();
                    os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                    os.close();
                    int code = u.getResponseCode();
                    String resp = read(code >= 400 ? u.getErrorStream() : u.getInputStream());
                    if (code == 200) {
                        JSONArray cands = new JSONObject(resp).optJSONArray("candidates");
                        StringBuilder sb = new StringBuilder();
                        if (cands != null && cands.length() > 0) {
                            JSONObject content = cands.getJSONObject(0).optJSONObject("content");
                            JSONArray parts = content == null ? null : content.optJSONArray("parts");
                            if (parts != null) {
                                for (int i = 0; i < parts.length(); i++) {
                                    JSONObject part = parts.getJSONObject(i);
                                    if (part.has("text") && !part.optBoolean("thought", false)) sb.append(part.getString("text"));
                                }
                            }
                        }
                        if (sb.length() > 0) return sb.toString().replaceAll("[*_#`]", "").trim();
                        last = new Exception("Boş cevap geldi");
                        break;
                    }
                    String msg = errMsg(resp);
                    if (code == 403 || (code == 400 && msg.contains("API key"))) throw new Exception("Anahtar çalışmıyor: " + msg);
                    if (code == 400 && k < 2 && msg.toLowerCase().contains("thinking")) continue;
                    last = new Exception(model + " " + code + ": " + msg);
                    if (code == 404 || code == 429 || code == 500 || code == 503) break;
                    throw last;
                }
            }
            throw last != null ? last : new Exception("Cevap alınamadı");
        }

        // ---- konuşma ve ekran
        void say(String t) {
            showOverlay(t);
            try { if (sr != null) sr.cancel(); } catch (Exception e) { }
            if (!ttsReady) { listenSoon(); return; }
            speaking = true;
            tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "u" + System.nanoTime());
        }

        void showOverlay(final String text) {
            h.post(new Runnable() {
                public void run() {
                    if (!Settings.canDrawOverlays(JarvisService.this)) return;
                    if (overlay == null) {
                        overlay = new Reactor(JarvisService.this);
                        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                                WindowManager.LayoutParams.MATCH_PARENT,
                                (int) (480 * getResources().getDisplayMetrics().density),
                                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                                PixelFormat.TRANSLUCENT);
                        lp.gravity = Gravity.BOTTOM;
                        try { wm.addView(overlay, lp); } catch (Exception e) { overlay = null; return; }
                        overlay.start();
                    }
                    overlay.text = text;
                    overlay.invalidate();
                    h.removeCallbacks(hideRun);
                    h.postDelayed(hideRun, 15000);
                }
            });
        }

        void hideOverlay() {
            if (overlay != null) {
                overlay.stop();
                try { wm.removeView(overlay); } catch (Exception e) { }
                overlay = null;
            }
        }
    }
}
