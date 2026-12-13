package com.shengqiong.glow;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioAttributes;
import android.media.MediaMetadata;
import android.media.VolumeProvider;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.text.TextUtils;

final class CastMediaSession {

    private final MediaSession session;
    private final VolumeProvider remoteVolume;
    private final Context appContext;
    private boolean volumeKeyControl;

    CastMediaSession(Context context, String targetName) {
        appContext = context.getApplicationContext();
        session = new MediaSession(appContext, "响投");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        remoteVolume = new VolumeProvider(VolumeProvider.VOLUME_CONTROL_ABSOLUTE,
                100, CastCoordinator.get().volumePercent()) {
            @Override
            public void onSetVolumeTo(int volume) {
                applyVolume(volume);
            }

            @Override
            public void onAdjustVolume(int direction) {
                applyVolume(getCurrentVolume() + direction * 5);
            }
        };
        volumeKeyControl = appContext.getSharedPreferences("shengqiong", Context.MODE_PRIVATE)
                .getBoolean(CastingService.PREF_VOLUME_KEY_CONTROL, true);
        if (volumeKeyControl) {
            session.setPlaybackToRemote(remoteVolume);
        } else {
            session.setPlaybackToLocal(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
        }
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(actions())
                .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
                .build());
        try {
            Intent open = new Intent(appContext, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            session.setSessionActivity(PendingIntent.getActivity(appContext, 0, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        } catch (Throwable ignored) {
        }
        session.setMetadata(metadata(targetName));
        session.setCallback(new MediaSession.Callback() {
            @Override
            public void onStop() {
                stopFromSystem();
            }

            @Override
            public void onPlay() {
                CastCoordinator c = CastCoordinator.get();
                if (!c.isSourcePlaying()) {
                    c.playSource();
                }
                pushNow();
            }

            @Override
            public void onPause() {
                CastCoordinator c = CastCoordinator.get();
                if (c.isDlnaProgress()) {
                    c.pauseSource();
                    pushNow();
                    return;
                }
                stopFromSystem();
            }

            @Override
            public void onSkipToPrevious() {
                CastCoordinator.get().skipToPrevious();
                pushNow();
            }

            @Override
            public void onSkipToNext() {
                CastCoordinator.get().skipToNext();
                pushNow();
            }

            @Override
            public void onSeekTo(long positionMs) {
                CastCoordinator.get().seekSource(positionMs);
                pushNow();
            }
        });
        session.setActive(true);
    }

    MediaSession.Token token() {
        return session.getSessionToken();
    }

    void updateTarget(String targetName) {
        session.setMetadata(metadata(targetName));
        remoteVolume.setCurrentVolume(CastCoordinator.get().volumePercent());
    }

    private long lastDurationMs = -1L;
    private String lastTitle = "";
    private String lastArtist = "";
    private int artworkSignature = -1;

    private static long actions() {
        return PlaybackState.ACTION_PLAY
                | PlaybackState.ACTION_PAUSE
                | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SEEK_TO
                | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                | PlaybackState.ACTION_SKIP_TO_NEXT
                | PlaybackState.ACTION_STOP;
    }

    private static int artworkSignature(byte[] artwork) {
        if (artwork == null || artwork.length == 0) {
            return -1;
        }
        return artwork.length * 31 + java.util.Arrays.hashCode(artwork);
    }

    void updateProgress(boolean playing, long positionMs, long durationMs) {
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(actions())
                .setState(playing ? PlaybackState.STATE_PLAYING
                        : PlaybackState.STATE_PAUSED,
                        Math.max(0L, positionMs), playing ? 1f : 0f)
                .build());
        long duration = Math.max(0L, durationMs);
        CastCoordinator c = CastCoordinator.get();
        String title = c.metaTitle();
        String artist = c.metaArtist();
        if (TextUtils.isEmpty(title)) {
            title = "响投";
        }
        if (TextUtils.isEmpty(artist)) {
            artist = TextUtils.isEmpty(targetName()) ? "HomePod · AirPlay 2" : targetName();
        }
        byte[] currentArtwork = c.metaArtworkRaw();
        int signature = artworkSignature(currentArtwork);
        if (duration != lastDurationMs || !title.equals(lastTitle) || !artist.equals(lastArtist)
                || signature != artworkSignature) {
            artworkSignature = signature;
            lastDurationMs = duration;
            lastTitle = title;
            lastArtist = artist;
            session.setMetadata(buildMetadata(title, artist, duration, currentArtwork));
        }
    }

    private MediaMetadata buildMetadata(String title, String artist, long durationMs,
                                        byte[] artworkJpeg) {
        MediaMetadata.Builder builder = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, "AirPlay 2")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, Math.max(0L, durationMs));
        if (artworkJpeg == null || artworkJpeg.length == 0) {
            return builder.build();
        }
        Bitmap artworkBitmap = null;
        try {
            artworkBitmap = BitmapFactory.decodeByteArray(artworkJpeg, 0, artworkJpeg.length);
        } catch (Throwable ignored) {
        }
        if (artworkBitmap != null) {
            builder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artworkBitmap)
                    .putBitmap(MediaMetadata.METADATA_KEY_ART, artworkBitmap);
        }
        return builder.build();
    }

    private void pushNow() {
        CastCoordinator c = CastCoordinator.get();
        updateProgress(c.isSourcePlaying(), c.metaPositionMs(), c.metaDurationMs());
    }

    private String targetName() {
        String name = CastCoordinator.get().targetName();
        return name == null ? "" : name;
    }

    void refreshVolume() {
        remoteVolume.setCurrentVolume(CastCoordinator.get().volumePercent());
    }

    void setVolumeKeyControl(boolean enabled) {
        volumeKeyControl = enabled;
        if (enabled) {
            remoteVolume.setCurrentVolume(CastCoordinator.get().volumePercent());
            session.setPlaybackToRemote(remoteVolume);
        } else {
            session.setPlaybackToLocal(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
        }
    }

    void release() {
        try {
            session.setActive(false);
        } catch (Throwable ignored) {
        }
        session.release();
    }

    private void stopFromSystem() {
        CastCoordinator.get().stop();
        try {
            appContext.stopService(new Intent(appContext, CastingService.class));
        } catch (Throwable ignored) {
        }
    }

    private void applyVolume(int volume) {
        int value = Math.max(0, Math.min(100, volume));
        if (notificationAllVolumeEnabled()) {
            CastCoordinator.get().setAllVolumes(value);
        } else {
            CastCoordinator.get().setVolume(value);
        }
        remoteVolume.setCurrentVolume(value);
    }

    private boolean notificationAllVolumeEnabled() {
        return appContext.getSharedPreferences("shengqiong", Context.MODE_PRIVATE)
                .getBoolean(CastingService.PREF_NOTIFICATION_VOLUME, true)
                && appContext.getSharedPreferences("shengqiong", Context.MODE_PRIVATE)
                .getBoolean(CastingService.PREF_NOTIFICATION_VOLUME_ALL, false);
    }

    private static MediaMetadata metadata(String targetName) {
        String artist = TextUtils.isEmpty(targetName) ? "HomePod · AirPlay 2" : targetName;
        return new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "响投")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, "AirPlay 2")
                .build();
    }
}
