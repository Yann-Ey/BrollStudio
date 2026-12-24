package com.moulberry.flashback;

import com.moulberry.flashback.record.Recorder;

/** Le strict nécessaire de Flashback, écrit pour les tests : le vrai mod n'est jamais une dépendance. */
public final class Flashback {
    public static Recorder RECORDER;
}
