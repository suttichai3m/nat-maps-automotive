package app.morphe.extension.mapsautomotive.patches;

import java.util.ArrayList;
import java.util.List;

/** Stores validated Maps URLs, independent of native processors and Android activities. */
final class NatSentTripInbox {
    private final List<String> pending = new ArrayList<>();

    NatSentTripInbox(String stored) {
        for (String link : stored.split("\\n")) offer(link);
    }

    boolean offer(String link) {
        if (link == null || link.isEmpty() || link.length() > 8192
                || link.chars().anyMatch(Character::isISOControl) || pending.contains(link)) return false;
        return pending.add(link);
    }

    String next() { return pending.isEmpty() ? null : pending.get(0); }
    boolean remove(String link) { return pending.remove(link); }
    String encode() { return String.join("\n", pending); }
}
