package com.sxwxbxr.hausclient.core;

public enum Kind {
    HOSTILE, NEUTRAL, ANIMAL, PLAYER, PET, VILLAGER;

    /** Pets and villagers are never a target, whatever the settings say. */
    public boolean isTarget(boolean players, boolean animals) {
        return switch (this) {
            case HOSTILE -> true;
            case PLAYER -> players;
            case NEUTRAL, ANIMAL -> animals;
            case PET, VILLAGER -> false;
        };
    }
}
