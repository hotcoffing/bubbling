package bubbling.server.service.game;

import bubbling.common.enums.GameType;
import bubbling.server.domain.GameResult;
import bubbling.server.domain.User;
import bubbling.server.store.GameResultStore;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public class GameResultService {

    private final GameResultStore store;

    public GameResultService(GameResultStore gameResultStore) {
        this.store = gameResultStore;
    }

    public GameResult create(
            User user,
            GameType gameType,
            int score
    ) {
        GameResult gameResult = GameResult.create(user, gameType, score);

        return store.save(gameResult);
    }

    public int getMyMax(User user, GameType gameType) {
        Objects.requireNonNull(user, "사용자는 필수입니다.");
        Objects.requireNonNull(gameType, "게임 타입 지정은 필수입니다.");

        return store.findByUserAndGameType(user, gameType)
                .stream()
                .mapToInt(GameResult::getScore)
                .max()
                .orElse(0);
    }

    public int getMyAvg(User user, GameType gameType) {
        Objects.requireNonNull(user, "사용자는 필수입니다.");
        Objects.requireNonNull(gameType, "게임 타입 지정은 필수입니다.");

        return (int) Math.round(
                store.findByUserAndGameType(user, gameType)
                        .stream()
                        .mapToInt(GameResult::getScore)
                        .average()
                        .orElse(0)
        );
    }

    public int getMySum(User user, GameType gameType) {
        Objects.requireNonNull(user, "사용자는 필수입니다.");
        Objects.requireNonNull(gameType, "게임 타입 지정은 필수입니다.");

        return store.findByUserAndGameType(user, gameType)
                .stream()
                .mapToInt(GameResult::getScore)
                .sum();
    }

    public List<GameResult> findAllByUserAndGame(User user, GameType gameType) {
        return store.findByUserAndGameType(user, gameType)
                .stream()
                .sorted(Comparator.comparing(GameResult::getCreatedAt).reversed())
                .toList();
    }
}
