package silverpoetry.rainium.source;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import org.chromium.build.annotations.Nullable;
import org.chromium.chrome.browser.tab.Tab;
import org.chromium.content_public.browser.WebContents;
import silverpoetry.rainium.browser.BrowserPrompt;
import silverpoetry.rainium.browser.DeviceChoices;
import silverpoetry.rainium.browser.HttpLogin;
import silverpoetry.rainium.browser.PageField;
import silverpoetry.rainium.browser.WebChoice;
import silverpoetry.rainium.chromium.SourceViewport;

/** Short-lived presentation for one tab and one WebContents. Native withdrawal is silent. */
public final class PageDialogs {
    private final SourceViewport mViewport;
    private final Tab mOwner;
    private final WebContents mPage;
    private final BooleanSupplier mCurrent;
    private @Nullable BrowserPrompt mPrompt;

    PageDialogs(SourceViewport viewport, Tab owner, WebContents page, BooleanSupplier current) {
        mViewport = viewport;
        mOwner = owner;
        mPage = page;
        mCurrent = current;
    }

    private boolean show(BrowserPrompt request) {
        if (!mCurrent.getAsBoolean() || !mViewport.prompt(mOwner.getId(), request)) {
            request.invalidate();
            return false;
        }
        mPrompt = request;
        return true;
    }

    public void withdraw() {
        BrowserPrompt prompt = mPrompt;
        mPrompt = null;
        mLogin = null;
        mUsb = null;
        if (prompt != null) {
            mViewport.withdraw(prompt);
            prompt.invalidate();
        }
    }

    private @Nullable HttpLogin mLogin;
    private @Nullable DeviceChoices mUsb;

    public boolean authenticate(Tab tab, String message,
            java.util.function.BiConsumer<@Nullable String, @Nullable String> answer) {
        if (tab != mOwner) return false;
        var login = new HttpLogin((name, secret) -> {
            boolean current = mCurrent.getAsBoolean();
            withdraw();
            answer.accept(current ? name : null, current ? secret : null);
        });
        mLogin = login;
        return show(BrowserPrompt.authenticate(message, login));
    }

    public void suggest(@Nullable String name, @Nullable String secret) {
        if (mLogin != null && mCurrent.getAsBoolean()) mLogin.suggest(name, secret);
    }

    public boolean usb(String origin, Consumer<String> answer) {
        var choices = new DeviceChoices();
        mUsb = choices;
        return show(BrowserPrompt.usb(origin, choices, id -> {
            boolean current = mCurrent.getAsBoolean();
            withdraw();
            answer.accept(current && id != null ? id : "");
        }));
    }

    public void usbReady() { if (mUsb != null) mUsb.ready(); }
    public void usbAdd(String id, String label) { if (mUsb != null) mUsb.add(id, label); }
    public void usbRemove(String id) { if (mUsb != null) mUsb.remove(id); }

    boolean repost(Tab tab) {
        if (mOwner != tab) return false;
        return show(BrowserPrompt.repost(confirmed -> {
            boolean proceed = confirmed && mCurrent.getAsBoolean();
            withdraw();
            if (mPage.isDestroyed()) return;
            if (proceed) mPage.getNavigationController().continuePendingReload();
            else mPage.getNavigationController().cancelPendingReload();
        }));
    }

    @Nullable Runnable options(String[] labels, boolean[] headings, boolean[] enabled,
            boolean multiple, int[] selected, Consumer<int @Nullable []> reply) {
        boolean[] chosen = new boolean[labels.length];
        for (int i : selected) {
            if (i >= 0 && i < labels.length) chosen[i] = true;
        }
        List<WebChoice.Row> rows = new ArrayList<>(labels.length);
        for (int i = 0; i < labels.length; i++) {
            rows.add(new WebChoice.Row(labels[i], headings[i], enabled[i], chosen[i]));
        }
        final class Menu {
            final WebChoice request = new WebChoice(rows, multiple, this::answer);
            void answer(int @Nullable [] picked) {
                mViewport.dismissMenu(request);
                reply.accept(mCurrent.getAsBoolean() ? picked : null);
            }
            void withdraw() {
                request.invalidate();
                mViewport.dismissMenu(request);
            }
        }
        var menu = new Menu();
        return mViewport.menu(mOwner.getId(), menu.request) ? menu::withdraw : null;
    }

    @Nullable Runnable time(String kind, double value, double min, double max, double step,
            double[] values, String[] labels, Consumer<@Nullable Double> reply) {
        if (kind.isEmpty()) return null;
        List<PageField.Suggestion> choices = new ArrayList<>(values.length);
        for (int i = 0; i < values.length; i++) {
            choices.add(new PageField.Suggestion(values[i], labels[i]));
        }
        var field = new PageField.Calendar(PageField.Kind.valueOf(kind), value, min, max, step,
                choices, selected -> {
                    withdraw();
                    reply.accept(mCurrent.getAsBoolean() ? selected : null);
                });
        return show(BrowserPrompt.picker(field)) ? this::withdraw : null;
    }

    @Nullable Runnable color(int initial, int[] colors, String[] labels, IntConsumer reply) {
        List<PageField.Suggestion> choices = new ArrayList<>(colors.length);
        for (int i = 0; i < colors.length; i++) {
            choices.add(new PageField.Suggestion(colors[i], labels[i]));
        }
        var field = new PageField.Colour(initial, choices, selected -> {
            withdraw();
            reply.accept(selected == null || !mCurrent.getAsBoolean() ? initial : selected.intValue());
        });
        return show(BrowserPrompt.picker(field)) ? this::withdraw : null;
    }
}
