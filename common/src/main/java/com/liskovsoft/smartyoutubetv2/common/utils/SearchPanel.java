package com.liskovsoft.smartyoutubetv2.common.utils;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.bumptech.glide.Glide;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;

import java.util.ArrayList;
import java.util.List;

import io.reactivex.disposables.Disposable;

/**
 * youtube_free: panel a la derecha del reproductor con dos vistas: Buscar (texto o voz) y Cola.
 * El video sigue sonando; elegir un resultado lo agrega a la cola.
 */
public final class SearchPanel {
    public interface OnPlay {
        void play(Video video);
    }

    private static View sPanel;
    private static Disposable sAction;
    private static SpeechRecognizer sSpeech;

    private SearchPanel() { }

    public static void hide() {
        if (sAction != null) {
            sAction.dispose();
            sAction = null;
        }
        if (sSpeech != null) {
            sSpeech.destroy();
            sSpeech = null;
        }
        if (sPanel != null && sPanel.getParent() instanceof ViewGroup) {
            ((ViewGroup) sPanel.getParent()).removeView(sPanel);
        }
        sPanel = null;
    }

    public static void show(final Activity activity, final OnPlay onPlay) {
        show(activity, onPlay, false);
    }

    /**
     * @param party true cuando se abre desde el menu (modo fiesta) y puede que no haya nada sonando.
     */
    public static void show(final Activity activity, final OnPlay onPlay, final boolean party) {
        ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null) {
            return;
        }
        hide();

        final float d = activity.getResources().getDisplayMetrics().density;
        final int width = (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.42f);

        final LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding((int) (12 * d), (int) (12 * d), (int) (12 * d), (int) (12 * d));
        panel.setBackgroundColor(Color.parseColor("#F2141414"));

        // Pestanas Buscar / Cola
        final LinearLayout tabs = new LinearLayout(activity);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        final TextView tabBuscar = button(activity, "Buscar", d);
        final TextView tabCola = button(activity, "Fiesta", d);
        tabs.addView(tabBuscar);
        tabs.addView(tabCola);
        final TextView tabModo = button(activity,
                ModoRelacionados.etiqueta(activity), d);
        tabModo.setOnClickListener(v -> {
            ModoRelacionados.alternar(activity);
            tabModo.setText(ModoRelacionados.etiqueta(activity));
        });
        tabs.addView(tabModo);
        panel.addView(tabs);

        final LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        final TextView btnPlay = button(activity, "Reproducir", d);
        final TextView btnShuffle = button(activity, "Mezclar", d);
        final TextView btnAdd = button(activity, "+ Agregar", d);
        final TextView btnClear = button(activity, "Limpiar", d);
        if (party) {
            actions.addView(btnPlay);
        }
        actions.addView(btnShuffle);
        actions.addView(btnAdd);
        actions.addView(btnClear);
        actions.setVisibility(View.GONE);
        panel.addView(actions);

        // Entrada + microfono
        final LinearLayout inputRow = new LinearLayout(activity);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText input = new EditText(activity);
        input.setHint("Buscar y agregar a la cola");
        input.setHintTextColor(Color.parseColor("#888888"));
        input.setTextColor(Color.WHITE);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(Color.parseColor("#272727"));
        inputBg.setCornerRadius(24 * d);
        input.setBackground(inputBg);
        input.setPadding((int) (16 * d), (int) (8 * d), (int) (16 * d), (int) (8 * d));
        inputRow.addView(input, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView mic = button(activity, "Voz", d);
        inputRow.addView(mic);
        panel.addView(inputRow);

        final TextView status = new TextView(activity);
        status.setTextColor(Color.parseColor("#AAAAAA"));
        status.setTextSize(13);
        status.setPadding((int) (4 * d), (int) (8 * d), 0, (int) (8 * d));
        panel.addView(status);

        final List<Video> items = new ArrayList<>();
        final boolean[] queueMode = {false};
        final ListView list = new ListView(activity);
        list.setDivider(null);
        list.setSelector(new ColorDrawable(Color.parseColor("#33FFFFFF")));
        final BaseAdapter adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return items.size();
            }

            @Override
            public Object getItem(int position) {
                return items.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                Video v = items.get(position);
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding((int) (6 * d), (int) (6 * d), (int) (6 * d), (int) (6 * d));

                ImageView thumb = new ImageView(activity);
                thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                thumb.setBackgroundColor(Color.parseColor("#272727"));
                row.addView(thumb, new LinearLayout.LayoutParams((int) (128 * d), (int) (72 * d)));
                if (v.cardImageUrl != null) {
                    Glide.with(activity).load(v.cardImageUrl).into(thumb);
                }

                LinearLayout texts = new LinearLayout(activity);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.setPadding((int) (10 * d), 0, 0, 0);
                boolean current = queueMode[0] && v == Playlist.instance().getCurrent();
                texts.addView(label(activity, (current ? "▶ " : "") + v.getTitle(), 14,
                        "#FFFFFF", 2));
                texts.addView(label(activity, v.getAuthor(), 12, "#AAAAAA", 1));
                row.addView(texts, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                return row;
            }
        };
        list.setAdapter(adapter);
        panel.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final Runnable showQueue = () -> {
            queueMode[0] = true;
            input.setVisibility(View.GONE);
            mic.setVisibility(View.GONE);
            actions.setVisibility(View.VISIBLE);
            items.clear();
            items.addAll(Playlist.instance().getAll());
            status.setText(items.isEmpty()
                    ? "Arma tu fiesta: toca + Agregar y busca canciones"
                    : items.size() + " en la cola. Elige una para reproducirla, subirla o "
                    + "quitarla. Al terminar sigue sola con artistas parecidos.");
            adapter.notifyDataSetChanged();
            list.requestFocus();
        };
        final Runnable showSearch = () -> {
            queueMode[0] = false;
            actions.setVisibility(View.GONE);
            input.setVisibility(View.VISIBLE);
            mic.setVisibility(View.VISIBLE);
            items.clear();
            status.setText("Elige un resultado para agregarlo a la cola. El video sigue sonando.");
            adapter.notifyDataSetChanged();
            input.requestFocus();
        };
        tabBuscar.setOnClickListener(v -> showSearch.run());
        tabCola.setOnClickListener(v -> showQueue.run());

        list.setOnItemClickListener((parent, view, position, id) -> {
            final Video v = items.get(position);
            if (!queueMode[0]) {
                v.fromQueue = true;
                Playlist.instance().add(v);
                MessageHelpers.showMessage(activity, String.format("%s: %s", v.getAuthor(),
                        activity.getString(R.string.added_to_playback_queue)));
                return;
            }
            new AlertDialog.Builder(activity)
                    .setTitle(v.getTitle())
                    .setItems(new CharSequence[]{"Reproducir ahora", "Poner siguiente",
                                    "Subir", "Bajar", "Quitar de la cola"},
                            (dialog, which) -> {
                                if (which == 0) {
                                    v.fromQueue = true;
                                    onPlay.play(v);
                                } else if (which == 1) {
                                    Playlist.instance().next(v);
                                } else if (which == 2) {
                                    Playlist.instance().move(v, -1);
                                } else if (which == 3) {
                                    Playlist.instance().move(v, 1);
                                } else {
                                    Playlist.instance().remove(v);
                                }
                                showQueue.run();
                            })
                    .show();
        });

        btnAdd.setOnClickListener(v -> showSearch.run());
        btnShuffle.setOnClickListener(v -> {
            Playlist.instance().shuffleAfterCurrent();
            showQueue.run();
        });
        btnClear.setOnClickListener(v -> {
            Playlist.instance().removeAllAfterCurrent();
            if (Playlist.instance().getCurrent() == null) {
                Playlist.instance().clear();
            }
            showQueue.run();
        });
        btnPlay.setOnClickListener(v -> {
            Video next = Playlist.instance().getNext();
            if (next == null && !Playlist.instance().getAll().isEmpty()) {
                next = Playlist.instance().getAll().get(0);
            }
            if (next != null) {
                next.fromQueue = true;
                onPlay.play(next);
                hide();
            } else {
                status.setText("Agrega canciones primero");
            }
        });

        final Runnable doSearch = () -> {
            String q = input.getText().toString().trim();
            if (q.isEmpty()) {
                return;
            }
            status.setText("Buscando…");
            items.clear();
            adapter.notifyDataSetChanged();
            if (sAction != null) {
                sAction.dispose();
            }
            sAction = YouTubeServiceManager.instance().getContentService()
                    .getSearchObserve(q, 0)
                    .subscribe(groups -> activity.runOnUiThread(() -> {
                        for (MediaGroup g : groups) {
                            for (Video v : VideoGroup.from(g).getVideos()) {
                                if (v.hasVideo()) {
                                    items.add(v);
                                }
                            }
                        }
                        status.setText(items.isEmpty() ? "Sin resultados"
                                : "Elige un resultado para agregarlo a la cola");
                        adapter.notifyDataSetChanged();
                        if (!items.isEmpty()) {
                            list.requestFocus();
                            list.setSelection(0);
                        }
                    }), error -> activity.runOnUiThread(() -> status.setText("No se pudo buscar")));
        };
        input.setOnEditorActionListener((tv, actionId, event) -> {
            doSearch.run();
            return true;
        });

        mic.setOnClickListener(v -> {
            if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
                status.setText("Este dispositivo no tiene reconocimiento de voz");
                return;
            }
            if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 7001);
                status.setText("Concede el permiso del micrófono y vuelve a tocar Voz");
                return;
            }
            if (sSpeech != null) {
                sSpeech.destroy();
            }
            sSpeech = SpeechRecognizer.createSpeechRecognizer(activity);
            sSpeech.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                    status.setText("Escuchando…");
                }

                @Override
                public void onBeginningOfSpeech() { }

                @Override
                public void onRmsChanged(float rmsdB) { }

                @Override
                public void onBufferReceived(byte[] buffer) { }

                @Override
                public void onEndOfSpeech() { }

                @Override
                public void onError(int error) {
                    status.setText("No te escuché, intenta de nuevo");
                }

                @Override
                public void onResults(Bundle results) {
                    List<String> r = results.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION);
                    if (r != null && !r.isEmpty()) {
                        input.setText(r.get(0));
                        doSearch.run();
                    }
                }

                @Override
                public void onPartialResults(Bundle partialResults) { }

                @Override
                public void onEvent(int eventType, Bundle params) { }
            });
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            sSpeech.startListening(intent);
        });

        View.OnKeyListener closeOnBack = (v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    hide();
                }
                return true;
            }
            return false;
        };
        input.setOnKeyListener(closeOnBack);
        list.setOnKeyListener(closeOnBack);
        tabBuscar.setOnKeyListener(closeOnBack);
        tabCola.setOnKeyListener(closeOnBack);
        tabModo.setOnKeyListener(closeOnBack);
        mic.setOnKeyListener(closeOnBack);
        btnPlay.setOnKeyListener(closeOnBack);
        btnShuffle.setOnKeyListener(closeOnBack);
        btnAdd.setOnKeyListener(closeOnBack);
        btnClear.setOnKeyListener(closeOnBack);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                width, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END);
        content.addView(panel, lp);
        sPanel = panel;
        if (party) {
            showQueue.run();
        } else {
            showSearch.run();
        }
    }

    private static TextView button(Activity ctx, String text, float d) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(14);
        t.setFocusable(true);
        t.setClickable(true);
        t.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#272727"));
        bg.setCornerRadius(20 * d);
        t.setBackground(bg);
        t.setPadding((int) (16 * d), (int) (8 * d), (int) (16 * d), (int) (8 * d));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins((int) (4 * d), (int) (4 * d), (int) (4 * d), (int) (4 * d));
        t.setLayoutParams(lp);
        return t;
    }

    private static TextView label(Activity ctx, String s, int sp, String color, int lines) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Color.parseColor(color));
        t.setMaxLines(lines);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }
}
