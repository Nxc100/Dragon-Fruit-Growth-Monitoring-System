package cn.dragonfruit.growth.plant;

import com.fasterxml.jackson.databind.JsonNode;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.time.LocalDate;

public final class PlantInput {
    private PlantInput() {}

    public record Cultivar(@NotBlank @Size(max = 80) String name, @Size(max = 1000) String description,
                           @Size(max = 1000) String pestNotes, Long expectedVersion) {}
    public record Thresholds(@NotNull JsonNode baseRanges, @NotNull JsonNode stageOverrides, @NotNull Long expectedVersion,
                             @Size(max = 255) String changeNote) {}
    public record Status(@NotNull Boolean enabled, @NotNull Long expectedVersion) {}
    public record Plot(@Size(max = 32) String plotCode, @NotBlank @Size(max = 80) String name, @Size(max = 80) String publicName,
                       @NotBlank String plotType, @Size(max = 255) String locationDescription, Long ownerId, Long expectedVersion) {}
    public record Reassign(@NotNull Long ownerId, @NotBlank @Size(max = 500) String reason, @NotNull Long expectedVersion) {}
    public record OpenBatch(@NotBlank @Size(max = 40) String batchCode, @NotNull Long plotId, @NotNull Long cultivarId,
                            @NotNull LocalDate plantingDate, @NotBlank String initialStage, String stageStartedAt, @Size(max = 500) String note) {}
    public record BatchEdit(@Size(max = 500) String note, @Size(max = 1000) String publicSummary, @NotNull Long expectedVersion) {}
    public record BatchAction(@NotNull Long expectedVersion, @Size(max = 500) String reason) {}
    public record Sample(@NotNull Long stageRecordId, @NotNull Long thresholdVersion, @NotNull JsonNode measurements,
                         @NotBlank String source, @Size(max = 500) String note) {}
    public record Correction(@NotNull JsonNode measurements, @NotBlank @Size(max = 500) String correctionReason,
                             @Size(max = 500) String note) {}
    public record AlertAction(@NotNull Long expectedVersion, String actionCode, @Size(max = 500) String note,
                              @Size(max = 255) String measure, String reasonCode, Long evidenceObservationId,
                              @Size(max = 500) String conclusion) {}
}
