package org.cef.browser;

import java.awt.Component;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import org.cef.CefClient;
import org.cef.callback.CefDragData;
import org.cef.handler.CefRenderHandler;
import org.cef.handler.CefScreenInfo;

/**
 * A browser with no window at all: Chromium draws the page for nobody and runs it as it would run a visible tab, at a size the
 * caller names. A security check, or a script a source runs, needs the page to run and not to be seen, and a page in any window,
 * even one far off the screen, takes the keyboard from whatever the reader is typing in when it starts.
 *
 * <p>It is Java, in JCEF's own package, because the base class every JCEF browser shares, {@code CefBrowser_N}, is not public,
 * and the one windowless browser JCEF ships draws through OpenGL into a window that must be on screen to give the page its size.
 * It is the one place the desktop app reaches into JCEF's package.
 */
public final class HeadlessBrowser extends CefBrowser_N implements CefRenderHandler {
    private static final int SCREEN_WIDTH = 1920;
    private static final int SCREEN_HEIGHT = 1080;
    private static final int TASKBAR_HEIGHT = 40;
    private static final int COLOR_DEPTH = 32;
    private static final int COLOR_DEPTH_PER_COMPONENT = 8;

    private final Rectangle view;
    // A page that reads the screen should find one larger than its own window, as on a desktop with a window that is not maximized.
    private final Rectangle screen = new Rectangle(0, 0, SCREEN_WIDTH, SCREEN_HEIGHT);
    private final Rectangle usable = new Rectangle(0, 0, SCREEN_WIDTH, SCREEN_HEIGHT - TASKBAR_HEIGHT);

    public HeadlessBrowser(CefClient client, String url, int width, int height) {
        super(client, url, null, null, null, null);
        view = new Rectangle(0, 0, width, height);
    }

    @Override
    public void createImmediately() {
        createBrowser(getClient(), 0L, getUrl(), true, false, null, getRequestContext());
    }

    @Override
    public Component getUIComponent() {
        return null;
    }

    @Override
    public CefRenderHandler getRenderHandler() {
        return this;
    }

    @Override
    protected CefBrowser_N createDevToolsBrowser(
            CefClient client, String url, CefRequestContext context, CefBrowser_N parent, Point inspectAt) {
        throw new UnsupportedOperationException("A headless browser has no developer tools window.");
    }

    @Override
    public CompletableFuture<BufferedImage> createScreenshot(boolean nativeResolution) {
        throw new UnsupportedOperationException("A headless browser keeps no picture of its page.");
    }

    @Override
    public Rectangle getViewRect(CefBrowser browser) {
        return view;
    }

    @Override
    public boolean getScreenInfo(CefBrowser browser, CefScreenInfo screenInfo) {
        screenInfo.Set(1.0, COLOR_DEPTH, COLOR_DEPTH_PER_COMPONENT, false, screen, usable);
        return true;
    }

    @Override
    public Point getScreenPoint(CefBrowser browser, Point viewPoint) {
        return viewPoint;
    }

    @Override
    public void onPopupShow(CefBrowser browser, boolean show) {}

    @Override
    public void onPopupSize(CefBrowser browser, Rectangle size) {}

    // The picture of the page is wanted by no one.
    @Override
    public void onPaint(
            CefBrowser browser, boolean popup, Rectangle[] dirtyRects, ByteBuffer buffer, int width, int height) {}

    @Override
    public void addOnPaintListener(Consumer<CefPaintEvent> listener) {}

    @Override
    public void setOnPaintListener(Consumer<CefPaintEvent> listener) {}

    @Override
    public void removeOnPaintListener(Consumer<CefPaintEvent> listener) {}

    @Override
    public boolean onCursorChange(CefBrowser browser, int cursorType) {
        return false;
    }

    @Override
    public boolean startDragging(CefBrowser browser, CefDragData dragData, int mask, int x, int y) {
        return false;
    }

    @Override
    public void updateDragCursor(CefBrowser browser, int operation) {}
}
