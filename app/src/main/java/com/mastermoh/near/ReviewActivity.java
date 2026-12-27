package com.mastermoh.near;

import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.VideoView;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import java.util.List;
import java.util.Locale;

public final class ReviewActivity extends AppCompatActivity {
    static final String EXTRA_SCRIPT_ID = "scriptId";
    static final String EXTRA_SCRIPT_TITLE = "scriptTitle";
    private TakeStore store;
    private String scriptId;
    private List<TakeStore.Take> takes;
    private int selectedIndex;
    private Uri currentUri;
    private LinearLayout root, takeStrip;
    private VideoView video;
    private MaterialButton favoriteButton, deleteButton, shareButton;
    private int restorePosition;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = new TakeStore(this);
        scriptId = getIntent().getStringExtra(EXTRA_SCRIPT_ID);
        String title = getIntent().getStringExtra(EXTRA_SCRIPT_TITLE);
        if (state != null) {
            selectedIndex = state.getInt("index", 0);
            restorePosition = state.getInt("position", 0);
        }

        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        setContentView(root); ScreenInsets.apply(this, root);

        MaterialToolbar toolbar = new MaterialToolbar(this);
        toolbar.setTitle(title != null && !title.trim().isEmpty() ? title.trim() + " · " + getString(R.string.review_title) : getString(R.string.review_title));
        toolbar.setTitleTextColor(getColor(R.color.near_reader_text));
        toolbar.setNavigationIconTint(getColor(R.color.near_reader_text));
        toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        toolbar.setNavigationContentDescription(R.string.back_to_script);
        toolbar.setNavigationOnClickListener(v -> finish());
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, -2));

        HorizontalScrollView stripScroll = new HorizontalScrollView(this);
        stripScroll.setHorizontalScrollBarEnabled(false);
        takeStrip = new LinearLayout(this);
        takeStrip.setOrientation(LinearLayout.HORIZONTAL);
        takeStrip.setPadding(dp(12), dp(6), dp(12), dp(8));
        stripScroll.addView(takeStrip);
        root.addView(stripScroll, new LinearLayout.LayoutParams(-1, -2));

        video = new VideoView(this);
        root.addView(video, new LinearLayout.LayoutParams(-1, 0, 1));
        MediaController controller = new MediaController(this);
        controller.setAnchorView(video);
        video.setMediaController(controller);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(dp(16), dp(12), dp(16), dp(16));

        favoriteButton = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        favoriteButton.setText(R.string.take_favorite);
        favoriteButton.setOnClickListener(v -> toggleFavorite());
        LinearLayout.LayoutParams favLp = new LinearLayout.LayoutParams(0, dp(52), 1); favLp.setMarginEnd(dp(8));
        actions.addView(favoriteButton, favLp);

        deleteButton = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        deleteButton.setText(R.string.delete);
        deleteButton.setOnClickListener(v -> confirmDelete());
        LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(0, dp(52), 1); delLp.setMarginEnd(dp(8));
        actions.addView(deleteButton, delLp);

        shareButton = new MaterialButton(this);
        shareButton.setText(R.string.share_video);
        shareButton.setOnClickListener(v -> shareCurrent());
        actions.addView(shareButton, new LinearLayout.LayoutParams(0, dp(52), 1));
        root.addView(actions, new LinearLayout.LayoutParams(-1, -2));

        loadTakes();
    }

    private void loadTakes() {
        takes = store.forScript(scriptId);
        if (takes.isEmpty()) {
            String legacy = getSharedPreferences("recordings", MODE_PRIVATE).getString("last", "");
            if (legacy.isEmpty()) {
                takeStrip.removeAllViews();
                video.stopPlayback();
                favoriteButton.setEnabled(false); deleteButton.setEnabled(false); shareButton.setEnabled(false);
                Snackbar.make(root, R.string.review_not_ready, Snackbar.LENGTH_LONG).show();
                return;
            }
            takeStrip.setVisibility(View.GONE);
            favoriteButton.setEnabled(false); deleteButton.setEnabled(false);
            playUri(Uri.parse(legacy));
            return;
        }
        takeStrip.setVisibility(View.VISIBLE);
        selectedIndex = Math.max(0, Math.min(takes.size() - 1, selectedIndex));
        renderTakeStrip();
        selectTake(selectedIndex);
    }

    private void renderTakeStrip() {
        takeStrip.removeAllViews();
        int total = takes.size();
        for (int i = 0; i < total; i++) {
            TakeStore.Take t = takes.get(i);
            int takeNumber = total - i;
            long sec = t.durationMs / 1000;
            String label = (t.favorite ? "★ " : "") + "Take " + takeNumber + (sec > 0 ? String.format(Locale.getDefault(), " · %d:%02d", sec / 60, sec % 60) : "");
            MaterialButton chip = new MaterialButton(this, null, i == selectedIndex
                    ? com.google.android.material.R.attr.materialButtonStyle
                    : com.google.android.material.R.attr.materialButtonOutlinedStyle);
            chip.setText(label);
            chip.setMinHeight(dp(40));
            final int index = i;
            chip.setOnClickListener(v -> { restorePosition = 0; selectTake(index); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(40));
            lp.setMarginEnd(dp(8));
            takeStrip.addView(chip, lp);
        }
    }

    private void selectTake(int index) {
        selectedIndex = index;
        TakeStore.Take take = takes.get(index);
        favoriteButton.setEnabled(true);
        favoriteButton.setText(take.favorite ? R.string.take_favorited : R.string.take_favorite);
        deleteButton.setEnabled(true);
        renderTakeStrip();
        playUri(Uri.parse(take.uri));
    }

    private void playUri(Uri uri) {
        currentUri = uri;
        shareButton.setEnabled(true);
        video.setVideoURI(uri);
        video.setOnPreparedListener(player -> {
            if (restorePosition > 0) { video.seekTo(restorePosition); restorePosition = 0; }
            video.start();
        });
        video.setOnErrorListener((player, what, extra) -> {
            shareButton.setEnabled(false);
            Snackbar.make(root, R.string.review_failed, Snackbar.LENGTH_INDEFINITE).show();
            return true;
        });
    }

    private void toggleFavorite() {
        if (takes == null || takes.isEmpty()) return;
        TakeStore.Take take = takes.get(selectedIndex);
        boolean fav = store.toggleFavorite(take.id);
        favoriteButton.setText(fav ? R.string.take_favorited : R.string.take_favorite);
        renderTakeStrip();
    }

    private void confirmDelete() {
        if (takes == null || takes.isEmpty()) return;
        TakeStore.Take take = takes.get(selectedIndex);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.delete_take_title)
                .setMessage(R.string.delete_take_body)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, w) -> {
                    video.stopPlayback();
                    store.delete(this, take.id);
                    loadTakes();
                }).show();
    }

    private void shareCurrent() {
        if (currentUri == null) return;
        Intent send = new Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, currentUri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri("Near video", currentUri));
        startActivity(Intent.createChooser(send, getString(R.string.share_video)));
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("index", selectedIndex);
        if (video != null) state.putInt("position", video.getCurrentPosition());
    }
    @Override protected void onStop() { if (video != null) video.pause(); super.onStop(); }
    @Override protected void onDestroy() { if (video != null) video.stopPlayback(); super.onDestroy(); }
}
