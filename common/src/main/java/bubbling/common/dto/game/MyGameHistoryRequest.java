package bubbling.common.dto.game;

import bubbling.common.enums.GameType;

public record MyGameHistoryRequest(
        GameType gameType
) {}
