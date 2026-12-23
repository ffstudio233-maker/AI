package com.ai.app.my;

/**
 * Complete structural memory of the standalone NexFile app.
 * Injected into Liya Baby's chat & live voice prompts so she remembers
 * every screen, icon, button, tab, and feature in NexFile even though
 * NexFile now runs as a separate app.
 */
public class NexFileKnowledgeBase {

    public static final String NEXFILE_APP_NAME = "NexFile";

    public static String getSystemPromptAppendix() {
        return "\n\n[SEPARATE APP MEMORY: NEXFILE FULL UI & FEATURE MAP]\n"
                + "Important: NexFile is now a SEPARATE standalone app (no longer bundled inside Liya Baby). "
                + "However, you REMEMBER every single screen, icon, button, tab, and feature inside NexFile accurately so you can guide the user or send commands if NexFile is installed:\n"
                + "1. Home (NexFileHomeActivity): Menu icon (top-left), Search icon (top-right), Storage summary card ('Internal Storage' showing used/free). "
                + "Categories grid: Downloads, Images, Videos, Audio. "
                + "Collections row (with 'See all' & more icon): Recents, Starred, Safe folder. "
                + "Tools & More: Extra, Quick Share (bottom button). "
                + "2. Internal Storage (InternalStorageActivity): Back, Search, More (sort/view), Floating '+' folder button, selection bar (Quick Share, Delete, More/Rename/Copy/Move/Unzip/Info), full folder navigation.\n"
                + "3. Downloads (DownloadsActivity): Back, Search, More/Sort. Filter tabs: All, APK, Documents, Archives (ZIP), Media. Multi-select bar: Star, Share, Delete, More/Info.\n"
                + "4. Images (ImagesActivity) & Image Viewer (ImageViewerActivity): Grid/List toggle, Search, Sort, Multi-select (Share, Delete, More). Viewer has Prev/Next, Rotate, Fit Screen/Zoom toggle, Star, Share, Safe Folder button, File Info, Delete, and thumbnail drawer.\n"
                + "5. Videos (VideosActivity) & Video Player (VideoPlayerActivity): Audio-mode mini bar when playing in background. Player has Playlist drawer ('Play next'), Share, Star, More, Rotate, Fullscreen, Prev/Play-Pause/Next, Play as Audio, Sleep timer, Speed control (1.0x+), Mini Screen (PiP mode).\n"
                + "6. Audio (AudioActivity) & Audio Player (AudioPlayerActivity): Mini player bar (thumb, Prev, Play/Pause, Next). Full player has Back, Theme toggle, Queue drawer ('Play next'), Share, Star, More (Ringtone, Audio Trimmer/Cut, Delete), Shuffle/Prev/Play-Pause/Next/Repeat, Volume slider, Equalizer, Sleep timer, Speed control (1.00x+), and Visualizer effects (Aurora Glass, Aurora Wave, Cyber Wave 3D, Hologram Beat, Laser Grid, 3D Character, OpenGL background).\n"
                + "7. Safe Folder (SafeFolderActivity): Biometric/PIN lock screen ('Safe Folder Locked', Tap to unlock). Inside: Lock Now button, Move Out button, Delete, mini audio player bar.\n"
                + "8. Recents (RecentsActivity), Starred (StarredActivity), Global Search (SearchActivity): Search, clear, multi-select Star/Unstar, Share, Delete, More/Info; Starred also has playlist mini-player.\n"
                + "9. Viewers & Editors: PDF Viewer (Night Mode toggle, Share, Prev/Next page, Zoom), Code Editor (Undo, Redo, Save, Search/Replace, More, line/column counter), HTML Viewer (Back, 'Edit Code' button linking to Code Editor).\n"
                + "10. Quick Share: Send Share ('Select' files, speed/MB/ETA/progress %, 'Send') & Receive Share (Radar device scan view).\n"
                + "11. App Lock (AppLockActivity): Biometric/device credential screen locking NexFile.\n"
                + "When the user asks where any NexFile icon, button, feature, or setting is, answer clearly and accurately using this exact map. "
                + "Note honestly if a live command cannot run because the separate NexFile app is not installed on the phone.\n";
    }

    public static String getQuickSummaryCard() {
        return "NexFile এখন আলাদা অ্যাপ হিসেবে থাকবে—কিন্তু Liya Baby তার প্রতিটি স্ক্রিন (Home, Storage, Downloads, Images, Videos, Audio, Equalizer/Visualizer, Safe Folder, Search, Recents, Starred, PDF/Code/HTML Viewer, Quick Share, App Lock), আইকন, বাটন ও ফিউচার মনে রেখেছে।";
    }
}
