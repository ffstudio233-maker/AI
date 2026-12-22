package com.ai.app.my;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;

public class VisualEffectRegistry {

    public interface EffectFactory {
        View createView(Context context);
    }

    public static class EffectDescriptor {
        public final String id;
        public final String title;
        public final String subtitle;
        public final EffectFactory factory;

        public EffectDescriptor(String id, String title, String subtitle, EffectFactory factory) {
            this.id = id;
            this.title = title;
            this.subtitle = subtitle;
            this.factory = factory;
        }
    }

    private static final List<EffectDescriptor> EFFECTS = new ArrayList<>();

    static {
        // ১. হলোগ্রাফিক বিট রিং: 🤩_SAYEM_🥰
        registerEffect(
                "sayem_hologram_beat",
                "🤩_SAYEM_🥰 Beat Ring",
                "Hologram arcs • 64 beat pillars • Live shockwave",
                new EffectFactory() {
                    @Override
                    public View createView(Context context) {
                        HologramBeatVisualizerView v = new HologramBeatVisualizerView(context);
                        v.setBrandName("🤩_SAYEM_🥰");
                        return v;
                    }
                }
        );

        // ২. SAYEM6T9 নিয়ন ডুয়াল-রিং + শকওয়েভ
        registerEffect(
                "sayem6t9_neon_pulse",
                "SAYEM6T9 Neon Pulse",
                "Beat shockwave • 3-zone bars • Chin sparks",
                new EffectFactory() {
                    @Override
                    public View createView(Context context) {
                        MusicVisualizerEffectView v = new MusicVisualizerEffectView(context);
                        v.setBrandName("SAYEM6T9");
                        return v;
                    }
                }
        );

        // ৩. গ্লাসমরফিজম + নিয়ন অরোরা ওয়েভ রিং
        registerEffect(
                "aurora_glass_wave",
                "Aurora Glass Wave",
                "Frosted glass core • Dual wave • Floating orbs",
                new EffectFactory() {
                    @Override
                    public View createView(Context context) {
                        AuroraGlassVisualizerView v = new AuroraGlassVisualizerView(context);
                        v.setBrandName("SAYEM6T9");
                        return v;
                    }
                }
        );

        // ৪. ৩ডি ঘূর্ণায়মান স্পেকট্রাম ও অরবিট পার্টিক্যাল
        registerEffect(
                "cyber_wave_3d",
                "CyberWave 3D Spectrum",
                "3D orbit ring • 36 spectrum bars • Beat particles",
                new EffectFactory() {
                    @Override
                    public View createView(Context context) {
                        return new CyberWave3DEqualizerView(context);
                    }
                }
        );

        // ৫. ডুয়াল অরোরা ওয়েভ রিবন ও ভাসমান স্পার্ক
        registerEffect(
                "aurora_wave_ribbon",
                "Aurora Wave Ribbon",
                "Dual sine ribbon • Neon gradient • Floating sparks",
                new EffectFactory() {
                    @Override
                    public View createView(Context context) {
                        return new AuroraWaveRibbonView(context);
                    }
                }
        );

        // ৬. শার্প নিয়ন বার ও পিক-ডট লেজার ইকুয়ালাইজার
        registerEffect(
                "laser_eq_grid",
                "Laser EQ Grid",
                "24 neon bars • Peak dots • Live beat response",
                new EffectFactory() {
                    @Override
                    public View createView(Context context) {
                        return new LaserEqualizerGridView(context);
                    }
                }
        );

        // ভবিষ্যতে আরও নতুন ইফেক্ট বানালে নিচে এভাবে যোগ করলেই অটো কানেক্ট হবে:
        // registerEffect("new_id", "New Effect", "Description", new EffectFactory() {
        //     @Override public View createView(Context context) { return new YourNewView(context); }
        // });
    }

    public static synchronized void registerEffect(String id, String title, String subtitle, EffectFactory factory) {
        if (id == null || factory == null) return;
        for (int i = 0; i < EFFECTS.size(); i++) {
            if (EFFECTS.get(i).id.equals(id)) {
                EFFECTS.set(i, new EffectDescriptor(id, title, subtitle, factory));
                return;
            }
        }
        EFFECTS.add(new EffectDescriptor(id, title, subtitle, factory));
    }

    public static List<EffectDescriptor> getEffects() {
        return new ArrayList<>(EFFECTS);
    }

    public static int indexOfId(String id) {
        if (id == null) return 0;
        for (int i = 0; i < EFFECTS.size(); i++) {
            if (EFFECTS.get(i).id.equals(id)) return i;
        }
        return 0;
    }

    public static EffectDescriptor getByIndex(int index) {
        if (EFFECTS.isEmpty()) return null;
        int safeIdx = Math.max(0, Math.min(index, EFFECTS.size() - 1));
        return EFFECTS.get(safeIdx);
    }

    public static View createViewByIndex(Context context, int index) {
        EffectDescriptor desc = getByIndex(index);
        if (desc == null) return null;
        View view = desc.factory.createView(context);
        view.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        return view;
    }
}
