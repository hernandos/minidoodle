package de.com.saenz.minidoodle.infrastructure.api.model;

import de.com.saenz.minidoodle.infrastructure.api.validation.Timeframed;
import de.com.saenz.minidoodle.infrastructure.api.validation.ValidTimeframe;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

@ValidTimeframe
@Schema(description = "Request payload to schedule a meeting with participants")
public record ScheduleMeetingRequest(
        @NotBlank(message = "Title must not be blank")
        @Size(max = 255, message = "Title must not exceed 255 characters")
        @Schema(description = "Title of the meeting", example = "Sprint Retrospective")
        String title,

        @Size(max = 1000, message = "Description must not exceed 1000 characters")
        @Schema(description = "Optional detailed description of the meeting agenda",
                example = "Reviewing Q4 deliverables and retrospective actions")
        String description,

        @NotBlank(message = "Organizer username must not be blank")
        @Schema(description = "Username of the user organizing the meeting", example = "alice")
        String organizerUsername,

        @Schema(description = "List of invited participant usernames. Each must have a matching FREE slot",
                example = "[\"bob\", \"charlie\"]")
        List<String> participantUsernames,

        @NotNull(message = "Start time must not be null")
        @Schema(description = "Meeting start timestamp in ISO-8601 UTC format", example = "2026-11-15T14:00:00Z")
        Instant startTime,

        @NotNull(message = "End time must not be null")
        @Schema(description = "Meeting end timestamp in ISO-8601 UTC format", example = "2026-11-15T15:00:00Z")
        Instant endTime
) implements Timeframed {
}
