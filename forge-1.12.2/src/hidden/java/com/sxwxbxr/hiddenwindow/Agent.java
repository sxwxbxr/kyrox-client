package com.sxwxbxr.hiddenwindow;

import java.awt.Canvas;
import java.awt.Dimension;
import java.awt.Frame;
import org.lwjgl.opengl.Display;

/**
 * -javaagent for test runs. LWJGL 2 cannot create an invisible window, but it can draw into an AWT canvas: the game
 * becomes a child of a frame that is never shown, so it has no window on screen, no focus and no mouse. Forge's splash
 * screen draws on the same display. The size stays that of the canvas.
 */
public final class Agent {
    /** Kept, or the canvas could be collected. */
    private static Frame frame;

    public static void premain(String args) throws Exception {
        Canvas canvas = new Canvas();
        canvas.setPreferredSize(new Dimension(1600, 900));
        frame = new Frame("hausclient test, never shown");
        frame.setFocusableWindowState(false);
        frame.add(canvas);
        // pack() creates the native windows without showing them.
        frame.pack();
        Display.setParent(canvas);
    }
}
