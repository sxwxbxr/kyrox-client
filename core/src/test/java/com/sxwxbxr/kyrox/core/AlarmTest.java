package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AlarmTest {
    @Test void warnsOnceAndAgainAfterItWasGood() {
        Alarm a = new Alarm();
        assertFalse(a.due("voll", false, 0));
        assertTrue(a.due("voll", true, 1));
        assertFalse(a.due("voll", true, 2 * Alarm.GAP));
        a.due("voll", false, 2 * Alarm.GAP);
        assertTrue(a.due("voll", true, 2 * Alarm.GAP + 1));
    }

    @Test void backAndForthIsOneWarning() {
        Alarm a = new Alarm();
        assertTrue(a.due("voll", true, 0));
        a.due("voll", false, 1);
        assertFalse(a.due("voll", true, 2));
        assertTrue(a.due("werkzeug", true, 2));
    }
}
