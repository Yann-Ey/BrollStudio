package com.moulberry.flashback.record;

import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

public class Recorder {
    public static class Metadata {
        public UUID replayIdentifier = new UUID(1, 2);
        public Map<Integer, ReplayMarker> replayMarkers = new TreeMap<>();
    }

    public int writtenTicks;
    public final Metadata metadata = new Metadata();
    public boolean closing;

    public void addMarker(ReplayMarker marker) {
        if (closing) throw new IllegalStateException("en train de se fermer");
        metadata.replayMarkers.put(writtenTicks, marker);
    }
}
