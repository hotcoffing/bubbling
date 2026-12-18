package bubbling.server.mapper;

import bubbling.common.dto.game.GameResultDto;
import bubbling.server.domain.GameResult;

public class GameResultMapper {
    private GameResultMapper() {}

    public static GameResultDto toDto(GameResult gameResult) {
        return new GameResultDto(
                gameResult.getId(),
                gameResult.getType(),
                gameResult.getScore(),
                gameResult.getCreatedAt().toString()
        );
    }
}
