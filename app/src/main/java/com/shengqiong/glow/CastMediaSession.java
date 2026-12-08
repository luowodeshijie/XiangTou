package com.shengqiong.glow;

import android.content.Context;
import android.content.Intent;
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
                .setActions(PlaybackState.ACTION_PLAY
                        | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_STOP)
                .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
                .build());
        session.setMetadata(metadata(targetName));
        session.setCallback(new MediaSession.Callback() {
            @Override
            public void onStop() {
                stopFromSystem();
            }

            @Override
            public void onPause() {

                stopFromSystem();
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
        CastCoordinator.get().setVolume(value);
        remoteVolume.setCurrentVolume(value);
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
