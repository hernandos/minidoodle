package de.com.saenz.minidoodle.domain.usecase;

import java.time.Instant;
import java.util.List;

/**
 * Command payload for scheduling a meeting.
 */
public record ScheduleMeetingCommand(
        String title,
        String description,
        String organizerUsername,
        List<String> participantUsernames,
        Instant startTime,
        Instant endTime
) {
    public ScheduleMeetingCommand {
        if (participantUsernames == null) {
            participantUsernames = List.of();
        }
        if (participantUsernames.stream().anyMatch(java.util.Objects::isNull)) {
            throw new IllegalArgumentException("Participant usernames must not contain null elements");
        }
    }
}
