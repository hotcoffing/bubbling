package bubbling.common.dto.game;

import bubbling.common.enums.GameType;

public record GameResultDto(
        String gameResultId,
        GameType gameType,
        int score,
        String createdAt
) {}
