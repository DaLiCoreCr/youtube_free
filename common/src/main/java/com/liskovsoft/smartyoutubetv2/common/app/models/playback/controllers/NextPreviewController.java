package com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.bumptech.glide.Glide;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Playlist;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.BasePlayerController;

/**
 * youtube_free: en los ultimos segundos muestra la miniatura y el titulo del video que sigue
 * en la cola de reproduccion.
 */
public class NextPreviewController extends BasePlayerController {
    private static final long SHOW_BEFORE_END_MS = 15_000;
    private static final long VISIBLE_MS = 12_000;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private View mCard;
    private Video mShownFor;

    @Override
    public void onSourceChanged(Video item) {
        hide();
        mShownFor = null;
    }

    @Override
    public void onTickle() {
        if (getPlayer() == null || getVideo() == null || mShownFor == getVideo()) {
            return;
        }

        long duration = getPlayer().getDurationMs();
        long position = getPlayer().getPositionMs();
        if (duration <= 0 || duration - position > SHOW_BEFORE_END_MS || duration < 2 * SHOW_BEFORE_END_MS) {
            return;
        }

        Video next = Playlist.instance().getNext();
        if (next == null) {
            return;
        }

        mShownFor = getVideo();
        show(next);
    }

    @Override
    public void onFinish() {
        hide();
    }

    private void show(Video next) {
        Activity activity = getActivity();
        if (activity == null) {
            return;
        }

        hide();

        float d = activity.getResources().getDisplayMetrics().density;

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setPadding((int) (8 * d), (int) (8 * d), (int) (12 * d), (int) (8 * d));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#E6141414"));
        bg.setCornerRadius(12 * d);
        card.setBackground(bg);
        card.setGravity(Gravity.CENTER_VERTICAL);

        ImageView thumb = new ImageView(activity);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(thumb, new LinearLayout.LayoutParams((int) (160 * d), (int) (90 * d)));

        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding((int) (12 * d), 0, 0, 0);

        TextView label = new TextView(activity);
        label.setText("A continuación");
        label.setTextColor(Color.parseColor("#AAAAAA"));
        label.setTextSize(12);
        texts.addView(label);

        TextView title = new TextView(activity);
        title.setText(next.getTitle());
        title.setTextColor(Color.WHITE);
        title.setTextSize(15);
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(title, new LinearLayout.LayoutParams((int) (220 * d), ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView author = new TextView(activity);
        author.setText(next.getAuthor());
        author.setTextColor(Color.parseColor("#AAAAAA"));
        author.setTextSize(12);
        author.setMaxLines(1);
        texts.addView(author);

        card.addView(texts);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        lp.setMargins(0, 0, (int) (32 * d), (int) (96 * d));

        ViewGroup root = activity.findViewById(android.R.id.content);
        if (root == null) {
            return;
        }
        root.addView(card, lp);
        mCard = card;

        String url = next.cardImageUrl;
        if (url != null) {
            Glide.with(activity).load(url).into(thumb);
        }

        mHandler.postDelayed(this::hide, VISIBLE_MS);
    }

    private void hide() {
        mHandler.removeCallbacksAndMessages(null);
        if (mCard != null && mCard.getParent() instanceof ViewGroup) {
            ((ViewGroup) mCard.getParent()).removeView(mCard);
        }
        mCard = null;
    }
}
