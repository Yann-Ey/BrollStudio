package com.moulberry.flashback.record;

public record ReplayMarker(int colour, MarkerPosition position, String description) {
    public record MarkerPosition() {}
}
