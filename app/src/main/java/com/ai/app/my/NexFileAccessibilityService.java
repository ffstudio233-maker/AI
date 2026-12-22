package com.ai.app.my;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class NexFileAccessibilityService extends AccessibilityService {

    private static WeakReference<NexFileAccessibilityService> activeRef = new WeakReference<NexFileAccessibilityService>(null);
    private final Handler handler = new Handler(Looper.getMainLooper());

    public static NexFileAccessibilityService getInstance() {
        return activeRef.get();
    }

    public static boolean isConnected() {
        return activeRef.get() != null;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        activeRef = new WeakReference<NexFileAccessibilityService>(this);
        NexFileCommandBus.ensureRegistered(getApplicationContext());
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Keep active ref warm
        if (activeRef.get() == null) {
            activeRef = new WeakReference<NexFileAccessibilityService>(this);
        }
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public boolean onUnbind(Intent intent) {
        activeRef = new WeakReference<NexFileAccessibilityService>(null);
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        activeRef = new WeakReference<NexFileAccessibilityService>(null);
        super.onDestroy();
    }

    private AccessibilityNodeInfo getBestRoot() {
        AccessibilityNodeInfo active = null;
        try {
            active = getRootInActiveWindow();
        } catch (Exception ignored) {}
        if (active != null && active.getPackageName() != null
                && "com.ai.app.my".equals(active.getPackageName().toString())) {
            return active;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                List<AccessibilityWindowInfo> windows = getWindows();
                if (windows != null) {
                    for (AccessibilityWindowInfo w : windows) {
                        AccessibilityNodeInfo root = w.getRoot();
                        if (root != null && root.getPackageName() != null
                                && "com.ai.app.my".equals(root.getPackageName().toString())) {
                            return root;
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return active;
    }

    private AccessibilityNodeInfo getAnyActiveRoot() {
        try {
            AccessibilityNodeInfo r = getRootInActiveWindow();
            if (r != null) return r;
        } catch (Exception ignored) {}
        return getBestRoot();
    }

    public void performBackAction() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                performGlobalAction(GLOBAL_ACTION_BACK);
            }
        });
    }

    public void performHomeAction() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                performGlobalAction(GLOBAL_ACTION_HOME);
            }
        });
    }

    public boolean performScroll(final String direction) {
        AccessibilityNodeInfo root = getBestRoot();
        if (root == null) return false;
        AccessibilityNodeInfo scrollable = findFirstScrollable(root);
        if (scrollable != null) {
            boolean forward = !"up".equalsIgnoreCase(direction) && !"top".equalsIgnoreCase(direction);
            boolean ok = scrollable.performAction(forward
                    ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                    : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
            if (ok) return true;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            int screenH = getResources().getDisplayMetrics().heightPixels;
            int screenW = getResources().getDisplayMetrics().widthPixels;
            float x = screenW * 0.5f;
            boolean up = "up".equalsIgnoreCase(direction) || "top".equalsIgnoreCase(direction);
            float y1 = up ? screenH * 0.30f : screenH * 0.72f;
            float y2 = up ? screenH * 0.75f : screenH * 0.25f;
            Path p = new Path();
            p.moveTo(x, y1);
            p.lineTo(x, y2);
            GestureDescription.StrokeDescription stroke = new GestureDescription.StrokeDescription(p, 0, 280);
            dispatchGesture(new GestureDescription.Builder().addStroke(stroke).build(), null, null);
            return true;
        }
        return false;
    }

    public boolean clickByTextOrDesc(final String query) {
        if (query == null || query.trim().isEmpty()) return false;
        AccessibilityNodeInfo root = getAnyActiveRoot();
        if (root == null) return false;
        AccessibilityNodeInfo match = findNodeByText(root, query.trim());
        if (match == null) {
            root = getBestRoot();
            if (root != null) match = findNodeByText(root, query.trim());
        }
        return clickNodeOrAncestor(match, false);
    }

    public boolean clickItemAt(final int index1Based, final boolean fromBottom) {
        AccessibilityNodeInfo root = getBestRoot();
        if (root == null) return false;
        List<AccessibilityNodeInfo> rows = collectListRowNodes(root);
        if (rows.isEmpty()) return false;
        int targetIdx = fromBottom ? (rows.size() - index1Based) : (index1Based - 1);
        if (targetIdx < 0 || targetIdx >= rows.size()) return false;
        return clickNodeOrAncestor(rows.get(targetIdx), false);
    }

    public void selectItemsStaggered(final List<Integer> indices1Based,
                                     final int rangeStart,
                                     final int rangeEnd,
                                     final boolean fromBottom,
                                     final String itemName,
                                     final Runnable onComplete) {
        AccessibilityNodeInfo root = getBestRoot();
        if (root == null) {
            if (onComplete != null) onComplete.run();
            return;
        }
        if (itemName != null && !itemName.trim().isEmpty()) {
            AccessibilityNodeInfo match = findRowByName(root, itemName.trim());
            if (match != null) {
                clickNodeOrAncestor(match, true);
            }
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (onComplete != null) onComplete.run();
                }
            }, 300);
            return;
        }

        final List<AccessibilityNodeInfo> rows = collectListRowNodes(root);
        if (rows.isEmpty()) {
            if (onComplete != null) onComplete.run();
            return;
        }

        final List<Integer> targets = new ArrayList<Integer>();
        if (indices1Based != null && !indices1Based.isEmpty()) {
            for (Integer idx1 : indices1Based) {
                if (idx1 == null) continue;
                int pos = fromBottom ? (rows.size() - idx1) : (idx1 - 1);
                if (pos >= 0 && pos < rows.size() && !targets.contains(pos)) {
                    targets.add(pos);
                }
            }
        } else {
            int s = Math.max(1, rangeStart);
            int e = Math.max(s, rangeEnd);
            for (int idx1 = s; idx1 <= e; idx1++) {
                int pos = fromBottom ? (rows.size() - idx1) : (idx1 - 1);
                if (pos >= 0 && pos < rows.size() && !targets.contains(pos)) {
                    targets.add(pos);
                }
            }
        }

        if (targets.isEmpty()) {
            if (onComplete != null) onComplete.run();
            return;
        }

        for (int i = 0; i < targets.size(); i++) {
            final int step = i;
            final AccessibilityNodeInfo targetNode = rows.get(targets.get(i));
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    clickNodeOrAncestor(targetNode, step == 0);
                    if (step == targets.size() - 1 && onComplete != null) {
                        handler.postDelayed(onComplete, 250);
                    }
                }
            }, i * 260L);
        }
    }

    public void performRenameFlow(final String newName, final Runnable onDone) {
        if (newName == null || newName.trim().isEmpty()) {
            if (onDone != null) onDone.run();
            return;
        }
        final String cleanName = newName.trim();
        AccessibilityNodeInfo root = getBestRoot();
        if (root != null) {
            AccessibilityNodeInfo renameBtn = findNodeByText(root, "Rename");
            if (renameBtn != null) {
                clickNodeOrAncestor(renameBtn, false);
            } else {
                AccessibilityNodeInfo more = findMoreOrOptionsButton(root);
                if (more != null) {
                    clickNodeOrAncestor(more, false);
                    handler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            AccessibilityNodeInfo menuRoot = getAnyActiveRoot();
                            if (menuRoot != null) {
                                AccessibilityNodeInfo rItem = findNodeByText(menuRoot, "Rename");
                                if (rItem != null) clickNodeOrAncestor(rItem, false);
                            }
                            fillRenameDialogAndConfirm(cleanName, onDone);
                        }
                    }, 350);
                    return;
                }
            }
        }
        fillRenameDialogAndConfirm(cleanName, onDone);
    }

    private void fillRenameDialogAndConfirm(final String newName, final Runnable onDone) {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                AccessibilityNodeInfo dlgRoot = getAnyActiveRoot();
                if (dlgRoot != null) {
                    AccessibilityNodeInfo edit = findFirstEditText(dlgRoot);
                    if (edit != null) {
                        edit.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                        Bundle args = new Bundle();
                        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newName);
                        edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
                    }
                    handler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            AccessibilityNodeInfo r2 = getAnyActiveRoot();
                            if (r2 != null) {
                                AccessibilityNodeInfo okBtn = findNodeByText(r2, "Rename");
                                if (okBtn == null) okBtn = findNodeByText(r2, "Save");
                                if (okBtn == null) okBtn = findNodeByText(r2, "OK");
                                if (okBtn != null) clickNodeOrAncestor(okBtn, false);
                            }
                            if (onDone != null) onDone.run();
                        }
                    }, 300);
                    return;
                }
                if (onDone != null) onDone.run();
            }
        }, 420);
    }

    public void performDeleteFlow(final Runnable onDone) {
        AccessibilityNodeInfo root = getBestRoot();
        if (root != null) {
            AccessibilityNodeInfo delBtn = findNodeByText(root, "Delete");
            if (delBtn == null) delBtn = findNodeByViewIdContains(root, "Delete");
            if (delBtn == null) delBtn = findNodeByViewIdContains(root, "delete");
            if (delBtn != null) {
                clickNodeOrAncestor(delBtn, false);
            } else {
                AccessibilityNodeInfo more = findMoreOrOptionsButton(root);
                if (more != null) {
                    clickNodeOrAncestor(more, false);
                    handler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            AccessibilityNodeInfo r = getAnyActiveRoot();
                            if (r != null) {
                                AccessibilityNodeInfo d = findNodeByText(r, "Delete");
                                if (d != null) clickNodeOrAncestor(d, false);
                            }
                            confirmDeleteDialog(onDone);
                        }
                    }, 350);
                    return;
                }
            }
        }
        confirmDeleteDialog(onDone);
    }

    private void confirmDeleteDialog(final Runnable onDone) {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                AccessibilityNodeInfo r = getAnyActiveRoot();
                if (r != null) {
                    AccessibilityNodeInfo btn = findNodeByText(r, "Delete");
                    if (btn == null) btn = findNodeByText(r, "Confirm");
                    if (btn == null) btn = findNodeByText(r, "OK");
                    if (btn == null) btn = findNodeByText(r, "Yes");
                    if (btn != null) clickNodeOrAncestor(btn, false);
                }
                if (onDone != null) onDone.run();
            }
        }, 450);
    }

    public void performSelectAllFlow() {
        AccessibilityNodeInfo root = getBestRoot();
        if (root == null) return;
        if (clickByTextOrDesc("Select all")) return;
        AccessibilityNodeInfo more = findMoreOrOptionsButton(root);
        if (more != null) {
            clickNodeOrAncestor(more, false);
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    AccessibilityNodeInfo r = getAnyActiveRoot();
                    if (r != null) {
                        AccessibilityNodeInfo sel = findNodeByText(r, "Select all");
                        if (sel != null) clickNodeOrAncestor(sel, false);
                    }
                }
            }, 350);
        }
    }

    public void performShareFlow() {
        AccessibilityNodeInfo root = getBestRoot();
        if (root == null) return;
        AccessibilityNodeInfo btn = findNodeByText(root, "Share");
        if (btn == null) btn = findNodeByViewIdContains(root, "Share");
        if (btn == null) btn = findNodeByViewIdContains(root, "share");
        if (btn != null) {
            clickNodeOrAncestor(btn, false);
        } else {
            AccessibilityNodeInfo more = findMoreOrOptionsButton(root);
            if (more != null) {
                clickNodeOrAncestor(more, false);
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        AccessibilityNodeInfo r = getAnyActiveRoot();
                        if (r != null) {
                            AccessibilityNodeInfo s = findNodeByText(r, "Share");
                            if (s != null) clickNodeOrAncestor(s, false);
                        }
                    }
                }, 350);
            }
        }
    }

    public boolean typeInSearchBox(final String query) {
        AccessibilityNodeInfo root = getBestRoot();
        if (root == null) return false;
        AccessibilityNodeInfo edit = findFirstEditText(root);
        if (edit == null) {
            AccessibilityNodeInfo sIcon = findNodeByViewIdContains(root, "Search");
            if (sIcon == null) sIcon = findNodeByViewIdContains(root, "search");
            if (sIcon != null) clickNodeOrAncestor(sIcon, false);
            return false;
        }
        edit.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query != null ? query : "");
        return edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    public String readScreenSummary() {
        AccessibilityNodeInfo root = getBestRoot();
        if (root == null) root = getAnyActiveRoot();
        if (root == null) return "স্ক্রিন পড়া যায়নি (NexFile সামনে নেই)।";

        Set<String> lines = new LinkedHashSet<String>();
        collectVisibleTexts(root, lines, 24);
        if (lines.isEmpty()) return "স্ক্রিনে কোনো লেখা পাওয়া যায়নি।";

        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (String line : lines) {
            if (count > 0) sb.append(" | ");
            sb.append(line);
            count++;
            if (count >= 16) break;
        }
        return sb.toString();
    }

    private void collectVisibleTexts(AccessibilityNodeInfo node, Set<String> out, int max) {
        if (node == null || out.size() >= max) return;
        if (!node.isVisibleToUser()) return;
        CharSequence t = node.getText();
        if (t != null) {
            String s = t.toString().trim();
            if (!s.isEmpty() && s.length() <= 120) {
                out.add(s);
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            collectVisibleTexts(node.getChild(i), out, max);
            if (out.size() >= max) break;
        }
    }

    private AccessibilityNodeInfo findFirstScrollable(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isScrollable() && node.isVisibleToUser()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findFirstScrollable(node.getChild(i));
            if (found != null) return found;
        }
        return null;
    }

    private AccessibilityNodeInfo findFirstEditText(AccessibilityNodeInfo node) {
        if (node == null) return null;
        CharSequence cls = node.getClassName();
        if (cls != null && cls.toString().contains("EditText") && node.isVisibleToUser()) {
            return node;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findFirstEditText(node.getChild(i));
            if (found != null) return found;
        }
        return null;
    }

    private AccessibilityNodeInfo findNodeByText(AccessibilityNodeInfo node, String query) {
        if (node == null) return null;
        String q = query.toLowerCase(Locale.ROOT);
        if (node.isVisibleToUser()) {
            CharSequence t = node.getText();
            CharSequence d = node.getContentDescription();
            if (t != null && t.toString().toLowerCase(Locale.ROOT).contains(q)) return node;
            if (d != null && d.toString().toLowerCase(Locale.ROOT).contains(q)) return node;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findNodeByText(node.getChild(i), query);
            if (found != null) return found;
        }
        return null;
    }

    private AccessibilityNodeInfo findNodeByViewIdContains(AccessibilityNodeInfo node, String token) {
        if (node == null) return null;
        String id = node.getViewIdResourceName();
        if (id != null && id.toLowerCase(Locale.ROOT).contains(token.toLowerCase(Locale.ROOT)) && node.isVisibleToUser()) {
            return node;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findNodeByViewIdContains(node.getChild(i), token);
            if (found != null) return found;
        }
        return null;
    }

    private AccessibilityNodeInfo findMoreOrOptionsButton(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo n = findNodeByViewIdContains(root, "more");
        if (n == null) n = findNodeByViewIdContains(root, "More");
        if (n == null) n = findNodeByText(root, "More options");
        return n;
    }

    private AccessibilityNodeInfo findRowByName(AccessibilityNodeInfo root, String name) {
        List<AccessibilityNodeInfo> rows = collectListRowNodes(root);
        String q = name.toLowerCase(Locale.ROOT);
        for (AccessibilityNodeInfo row : rows) {
            Set<String> texts = new LinkedHashSet<String>();
            collectVisibleTexts(row, texts, 8);
            for (String s : texts) {
                if (s.toLowerCase(Locale.ROOT).contains(q)) return row;
            }
        }
        return findNodeByText(root, name);
    }

    private List<AccessibilityNodeInfo> collectListRowNodes(AccessibilityNodeInfo root) {
        List<AccessibilityNodeInfo> rows = new ArrayList<AccessibilityNodeInfo>();
        AccessibilityNodeInfo list = findRecyclerOrList(root);
        if (list != null) {
            for (int i = 0; i < list.getChildCount(); i++) {
                AccessibilityNodeInfo child = list.getChild(i);
                if (child != null && child.isVisibleToUser()) {
                    Rect r = new Rect();
                    child.getBoundsInScreen(r);
                    if (r.width() > 40 && r.height() > 30) {
                        rows.add(child);
                    }
                }
            }
        }
        return rows;
    }

    private AccessibilityNodeInfo findRecyclerOrList(AccessibilityNodeInfo node) {
        if (node == null) return null;
        CharSequence cls = node.getClassName();
        if (cls != null && node.isVisibleToUser()) {
            String c = cls.toString();
            if ((c.contains("RecyclerView") || c.contains("ListView") || c.contains("GridView"))
                    && node.getChildCount() > 0) {
                return node;
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findRecyclerOrList(node.getChild(i));
            if (found != null) return found;
        }
        return null;
    }

    private boolean clickNodeOrAncestor(AccessibilityNodeInfo node, boolean longClick) {
        AccessibilityNodeInfo cur = node;
        for (int depth = 0; cur != null && depth < 6; depth++) {
            if (longClick && cur.isLongClickable()) {
                if (cur.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return true;
            }
            if (!longClick && cur.isClickable()) {
                if (cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
            }
            cur = cur.getParent();
        }
        if (node != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Rect rect = new Rect();
            node.getBoundsInScreen(rect);
            if (!rect.isEmpty()) {
                Path p = new Path();
                p.moveTo(rect.centerX(), rect.centerY());
                long dur = longClick ? 650L : 60L;
                GestureDescription.StrokeDescription stroke = new GestureDescription.StrokeDescription(p, 0, dur);
                return dispatchGesture(new GestureDescription.Builder().addStroke(stroke).build(), null, null);
            }
        }
        return false;
    }
}
