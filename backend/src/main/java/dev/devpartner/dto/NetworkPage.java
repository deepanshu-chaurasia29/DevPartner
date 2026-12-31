package dev.devpartner.dto;

import java.util.List;
import java.util.UUID;

/** The workspace asks for one list at a time.
 * <p>Responsibility — Return a bounded page, a stable cursor and the selected chat even outside the page.
 */
public record NetworkPage(List<Person> people, String next, Person selected) {
    /** Responsibility — Show a member's permitted labels and unread count without exposing account IDs. */
    public record Person(UUID developerKey, String username, String name, String avatar, String messages,
                         String calls, String introduction, long unread) {}

    /** Responsibility — Populate the navigation and profile without loading entire contact lists. */
    public record Counts(long incoming, long connected, long unread) {}
}
