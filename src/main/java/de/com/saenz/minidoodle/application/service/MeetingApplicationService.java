package de.com.saenz.minidoodle.application.service;

import de.com.saenz.minidoodle.domain.exception.ResourceNotFoundException;
import de.com.saenz.minidoodle.domain.model.Meeting;
import de.com.saenz.minidoodle.domain.model.TimeSlot;
import de.com.saenz.minidoodle.domain.model.User;
import de.com.saenz.minidoodle.domain.repository.MeetingRepository;
import de.com.saenz.minidoodle.domain.repository.TimeSlotRepository;
import de.com.saenz.minidoodle.domain.repository.UserRepository;
import de.com.saenz.minidoodle.domain.usecase.CancelMeetingUseCase;
import de.com.saenz.minidoodle.domain.usecase.ScheduleMeetingCommand;
import de.com.saenz.minidoodle.domain.usecase.ScheduleMeetingUseCase;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Application service orchestrating meeting scheduling and cancellation.
 * Enforces proactive availability by requiring pre-existing FREE slots for organizer and all participants,
 * atomically transitioning them to BUSY, and persisting the meeting.
 * Releasing slots back to FREE upon meeting cancellation.
 */
@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class MeetingApplicationService implements ScheduleMeetingUseCase, CancelMeetingUseCase {

    private final MeetingRepository meetingRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final UserRepository userRepository;
    private final Optional<MeterRegistry> meterRegistry;

    private static void validateSlotsAreFree(Instant start, Instant end, List<TimeSlot> slots) {
        List<TimeSlot> busySlots = slots.stream()
                                        .filter(slot -> !slot.isFree())
                                        .toList();
        if (!busySlots.isEmpty()) {
            log.warn("Meeting schedule failed: Slots already busy for users {} in [{} - {}]",
                     busySlots.stream().map(slot -> slot.getUser().getId()).toList(), start, end);
            throw new IllegalStateException(
                    String.format("Users %s are not available: slots for timeframe [%s - %s] are already busy",
                                  busySlots.stream().map(slot -> slot.getUser().getId()).toList(), start, end)
            );
        }
    }

    private static void validateUsersHaveMatchingSlots(Set<Long> allUserIds,
                                                       Instant start,
                                                       Instant end,
                                                       List<TimeSlot> slots) {
        Set<Long> usersWithSlots = slots.stream()
                                        .map(slot -> slot.getUser().getId())
                                        .collect(Collectors.toUnmodifiableSet());


        List<Long> usersWithoutSlots = allUserIds.stream()
                                                 .filter(userId -> !usersWithSlots.contains(userId))
                                                 .toList();
        if (!usersWithoutSlots.isEmpty()) {
            log.warn("Meeting schedule failed: Users {} have no matching slot for [{} - {}]",
                     usersWithoutSlots, start, end);
            throw new IllegalStateException(
                    String.format("Users %s are not available: no matching slot found for timeframe [%s - %s]",
                                  usersWithoutSlots, start, end)
            );
        }
    }

    @Override
    public Meeting scheduleMeeting(ScheduleMeetingCommand command) {
        validateMeetingCommand(command);

        log.info("Attempting to schedule meeting '{}' for organizer '{}' with {} participants",
                 command.title(), command.organizerUsername(), command.participantUsernames().size());

        User organizer = userRepository.findByUsername(command.organizerUsername())
                                       .orElseThrow(() -> {
                                           log.warn("Meeting schedule failed: Organizer not found with username '{}'",
                                                    command.organizerUsername());
                                           return new ResourceNotFoundException("Organizer not found with username: " + command.organizerUsername());
                                       });

        Set<String> allUsernames = new LinkedHashSet<>();
        allUsernames.add(command.organizerUsername());
        allUsernames.addAll(command.participantUsernames());

        log.debug("Verifying availability of {} total users: {}", allUsernames.size(), allUsernames);

        validateAllUsernamesExist(allUsernames);

        List<User> users = userRepository.findByUsernames(allUsernames);
        Set<Long> allUserIds = users.stream().map(User::getId).collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));

        List<TimeSlot> slotsToConsume = validateAndMarkSlotsAsBusy(allUserIds, command.startTime(), command.endTime());

        // Persist slot state transitions (optimistic locking @Version protects against concurrent booking)
        log.debug("Persisting {} transitioned BUSY slots with optimistic locking check", slotsToConsume.size());
        List<TimeSlot> persistedSlots = timeSlotRepository.saveAll(slotsToConsume);

        // Build and persist Meeting
        log.debug("Building Meeting entity '{}' and linking {} consumed slots", command.title(), persistedSlots.size());
        Meeting meeting = Meeting.of(command.title(), command.description(), organizer);
        for (TimeSlot slot : persistedSlots) {
            meeting.addConsumedSlot(slot);
        }

        Meeting savedMeeting = meetingRepository.save(meeting);
        log.info("Successfully scheduled meeting id: {} ('{}') consuming {} slots",
                 savedMeeting.getId(), savedMeeting.getTitle(), savedMeeting.getTimeSlots().size());

        meterRegistry.ifPresent(registry -> registry.counter("meetings.scheduled.total").increment());

        return savedMeeting;
    }

    private List<TimeSlot> validateAndMarkSlotsAsBusy(Set<Long> allUserIds, Instant start, Instant end) {
        List<TimeSlot> slots = timeSlotRepository.findByUserIdsAndStartTimeAndEndTime(List.copyOf(allUserIds),
                                                                                      start,
                                                                                      end);

        validateUsersHaveMatchingSlots(allUserIds, start, end, slots);
        validateSlotsAreFree(start, end, slots);

        slots.forEach(slot -> {
            log.trace("Found matching FREE slot id: {} for user: {} in [{} - {}]",
                      slot.getId(), slot.getUser().getId(), start, end);
            slot.markAsBusy();
        });
        return slots;
    }

    private void validateAllUsernamesExist(Collection<String> usernames) {
        List<String> missing = userRepository.findMissingUsernames(usernames);
        if (!missing.isEmpty()) {
            log.warn("Meeting schedule failed: Users not found with usernames {}", missing);
            throw new ResourceNotFoundException("Users not found with usernames: " + missing);
        }
    }

    @Override
    public void cancelMeeting(Long meetingId) {
        if (meetingId == null) {
            log.warn("cancelMeeting failed: meetingId is null");
            throw new IllegalArgumentException("Meeting ID must not be null");
        }

        log.info("Attempting to cancel meeting id: {}", meetingId);
        Meeting meeting = meetingRepository.findById(meetingId)
                                           .orElseThrow(() -> {
                                               log.warn("cancelMeeting failed: Meeting not found with id {}",
                                                        meetingId);
                                               return new ResourceNotFoundException("Meeting not found with id: " + meetingId);
                                           });

        log.debug("Reverting {} consumed slots back to FREE status for meeting id: {}",
                  meeting.getTimeSlots().size(),
                  meetingId);
        for (TimeSlot slot : meeting.getTimeSlots()) {
            slot.markAsFree();
        }
        timeSlotRepository.saveAll(meeting.getTimeSlots());
        meetingRepository.deleteById(meetingId);

        log.info("Cancelled meeting id: {} and reverted {} slots to FREE", meetingId, meeting.getTimeSlots().size());
    }

    private void validateMeetingCommand(ScheduleMeetingCommand command) {
        if (command == null) {
            log.warn("Command validation failed: command is null");
            throw new IllegalArgumentException("ScheduleMeetingCommand must not be null");
        }
        if (command.title() == null || command.title().isBlank()) {
            log.warn("Command validation failed: title is blank");
            throw new IllegalArgumentException("Meeting title must not be blank");
        }
        if (command.organizerUsername() == null || command.organizerUsername().isBlank()) {
            log.warn("Command validation failed: organizerUsername is blank or null");
            throw new IllegalArgumentException("Organizer username must not be blank");
        }
        if (command.startTime() == null || command.endTime() == null) {
            log.warn("Command validation failed: null start or end time");
            throw new IllegalArgumentException("Meeting start time and end time must not be null");
        }
        if (!command.startTime().isBefore(command.endTime())) {
            log.warn("Command validation failed: start [{}] is not before end [{}]",
                     command.startTime(),
                     command.endTime());
            throw new IllegalArgumentException("Meeting start time must be strictly before end time");
        }
        if (command.participantUsernames() != null && command.participantUsernames().stream().anyMatch(Objects::isNull)) {
            log.warn("Command validation failed: participantUsernames contains null");
            throw new IllegalArgumentException("Participant usernames must not contain null elements");
        }
    }
}
