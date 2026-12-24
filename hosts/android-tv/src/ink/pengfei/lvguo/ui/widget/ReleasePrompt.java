package ink.pengfei.lvguo.ui.widget;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import ink.pengfei.lvguo.App;
import ink.pengfei.lvguo.ui.Ui;

/**
 * 升级后询问：尝试这一版的新功能配置，还是保持原来的用法。
 *
 * 每次发布若新增了“会改变使用习惯、且设置里能切回老行为”的功能，
 * 在 PROFILES 末尾追加一条即可；旧条目保留，跨版本升级会合并到同一个弹窗里一次问完。
 */
public final class ReleasePrompt {
    private static final String KEY_CHOICE_PREFIX = "release_choice_";
    private static final String CHOICE_NEW = "new";
    private static final String CHOICE_OLD = "old";
    private static final String CHOICE_SKIP = "skip";

    /** 把一组设置写进 SharedPreferences.Editor（只写列出的键，其他设置不动）。 */
    public interface Apply { void apply(SharedPreferences.Editor editor); }

    public static final class Profile {
        final int versionCode;
        final String versionName;
        final String title;
        final String[] items;
        final Apply next, prev;

        public Profile(int versionCode, String versionName, String title, String[] items, Apply next, Apply prev) {
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.title = title;
            this.items = items;
            this.next = next;
            this.prev = prev;
        }
    }

    private static final Profile[] PROFILES = {
            // 后续有会改变使用习惯、且设置里能切回的新功能时，在这里追加配置组。
    };

    private ReleasePrompt() { }

    /** App.onCreate 里在覆盖 last_seen_app_version 后调用；新装用户直接跳过当前已有配置组，不弹窗。 */
    public static void onAppStart(SharedPreferences prefs, int previousVersion, int currentVersion) {
        if (previousVersion == currentVersion || previousVersion > currentVersion) return;
        boolean freshInstall = previousVersion == 0 && !prefs.getBoolean("usage_consent", false);
        if (!freshInstall) return;
        SharedPreferences.Editor e = prefs.edit();
        boolean changed = false;
        for (Profile p : PROFILES) {
            if (p.versionCode <= currentVersion && !prefs.contains(choiceKey(p.versionCode))) {
                e.putString(choiceKey(p.versionCode), CHOICE_SKIP);
                changed = true;
            }
        }
        if (changed) e.apply();
    }

    /** 当前是否有升级后还没选过的配置组（不弹窗）。 */
    public static boolean hasPending(Activity host) {
        if (host == null || host.isFinishing() || host.isDestroyed()) return false;
        return !pending(App.prefs(), currentVersionCode(host)).isEmpty();
    }

    /** 有待选配置组时弹窗；返回 true 表示已弹出。 */
    public static boolean showPendingIfAny(Activity host, Runnable onDone) {
        if (host == null || host.isFinishing() || host.isDestroyed()) return false;
        List<Profile> list = pending(App.prefs(), currentVersionCode(host));
        if (list.isEmpty()) return false;
        show(host, list, onDone);
        return true;
    }

    private static List<Profile> pending(SharedPreferences prefs, int currentVersion) {
        List<Profile> out = new ArrayList<>();
        for (Profile p : PROFILES) {
            if (p.versionCode <= currentVersion && !prefs.contains(choiceKey(p.versionCode))) out.add(p);
        }
        Collections.sort(out, (a, b) -> Integer.compare(a.versionCode, b.versionCode));
        return out;
    }

    private static String choiceKey(int versionCode) { return KEY_CHOICE_PREFIX + versionCode; }

    private static int currentVersionCode(Activity host) {
        try {
            android.content.pm.PackageInfo pi = host.getPackageManager().getPackageInfo(host.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? (int) pi.getLongVersionCode() : pi.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    private static void applyChoice(List<Profile> list, boolean next) {
        SharedPreferences.Editor e = App.prefs().edit();
        for (Profile p : list) (next ? p.next : p.prev).apply(e);
        for (Profile p : list) e.putString(choiceKey(p.versionCode), next ? CHOICE_NEW : CHOICE_OLD);
        e.apply();
    }

    private static void show(final Activity host, final List<Profile> list, final Runnable onDone) {
        final Dialog dialog = new Dialog(host);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final LinearLayout panel = Ui.column(host);
        Ui.padding(panel, 28, 24, 28, 22);
        panel.setBackground(Ui.roundStroke(host, Ui.SURFACE, 18, Ui.SEPARATOR, 1));

        String heading = list.size() == 1
                ? (list.get(0).versionName + " 有新变化")
                : ("有 " + list.size() + " 个版本的新变化");
        panel.addView(Ui.text(host, heading, 22, Ui.TEXT, true), Ui.lp(-1, -2));
        TextView intro = Ui.text(host, "这些改动会改变部分操作习惯，可以试试新配置，也可以先保持原来的用法。之后仍可在设置中单独调整。", 14, Ui.TEXT_2, false);
        intro.setLineSpacing(Ui.dp(host, 4), 1f);
        LinearLayout.LayoutParams ilp = Ui.lp(-1, -2);
        ilp.topMargin = Ui.dp(host, 10);
        panel.addView(intro, ilp);

        LinearLayout body = Ui.column(host);
        Ui.padding(body, 0, 12, 0, 4);
        for (int i = 0; i < list.size(); i++) {
            Profile p = list.get(i);
            String head = list.size() > 1 ? (p.versionName + " · " + p.title) : p.title;
            TextView h = Ui.text(host, head, 16, Ui.TEXT, true);
            LinearLayout.LayoutParams hlp = Ui.lp(-1, -2);
            hlp.topMargin = Ui.dp(host, i == 0 ? 2 : 16);
            body.addView(h, hlp);
            for (String item : p.items) {
                TextView line = Ui.text(host, "· " + item, 15, Ui.TEXT_2, false);
                line.setLineSpacing(Ui.dp(host, 4), 1f);
                LinearLayout.LayoutParams llp = Ui.lp(-1, -2);
                llp.topMargin = Ui.dp(host, 8);
                body.addView(line, llp);
            }
        }

        int width = Math.min(Ui.dp(host, 520), host.getResources().getDisplayMetrics().widthPixels - Ui.dp(host, 40));
        // 扣掉 Dialog 窗口默认左右内缩（约 32dp）与面板左右内边距（56dp），保证折行测量和实际一致。
        int contentWidth = Math.max(Ui.dp(host, 160), width - Ui.dp(host, 96));
        body.measure(View.MeasureSpec.makeMeasureSpec(contentWidth, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int maxHeight = Math.max(Ui.dp(host, 72), host.getResources().getDisplayMetrics().heightPixels - Ui.dp(host, 280));
        int bodyHeight = Math.min(maxHeight, Math.max(Ui.dp(host, 40), body.getMeasuredHeight()));

        ScrollView scroll = new FocusScrollView(host);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.addView(body, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams slp = Ui.lp(-1, bodyHeight);
        slp.topMargin = Ui.dp(host, 8);
        panel.addView(scroll, slp);

        LinearLayout actions = Ui.row(host);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams alp = Ui.lp(-1, -2);
        alp.topMargin = Ui.dp(host, 20);
        panel.addView(actions, alp);

        final boolean[] decided = {false};
        final TextView keep = Ui.action(host, "保持原来的用法", -1, false);
        keep.setMinWidth(Ui.dp(host, 132));
        keep.setOnClickListener(v -> {
            if (decided[0]) return;
            decided[0] = true;
            applyChoice(list, false);
            dialog.dismiss();
        });
        actions.addView(keep, Ui.lp(-2, Ui.dp(host, 46)));

        final TextView tryNew = Ui.action(host, "试试新功能", -1, true);
        tryNew.setMinWidth(Ui.dp(host, 132));
        tryNew.setOnClickListener(v -> {
            if (decided[0]) return;
            decided[0] = true;
            applyChoice(list, true);
            dialog.dismiss();
        });
        LinearLayout.LayoutParams nlp = Ui.lp(-2, Ui.dp(host, 46));
        nlp.leftMargin = Ui.dp(host, 18);
        actions.addView(tryNew, nlp);

        dialog.setContentView(panel);
        Ui.popIn(panel);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setCancelable(true);
        Ui.closeOnBack(dialog);
        dialog.setOnDismissListener(d -> {
            // 返回键 / 关闭视同保持原来的用法，同样记录，避免反复打扰。
            if (!decided[0]) {
                decided[0] = true;
                if (!host.isFinishing() && !host.isDestroyed()) applyChoice(list, false);
            }
            if (onDone != null) onDone.run();
        });
        dialog.show();

        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(width, -2);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(.65f);
        }
        keep.setFocusableInTouchMode(true);
        keep.requestFocus();
        keep.post(keep::requestFocus);
    }
}
