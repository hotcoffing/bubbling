package bubbling.common.dto.game;

import bubbling.common.enums.GameType;

import java.util.List;

public record MyGameHistoryResponse(
        GameType gameType,
        int maxScore,
        int totalScore,
        double averageScore,
        List<GameResultDto> history
) {}