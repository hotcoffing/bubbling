package bubbling.server.store;

import bubbling.common.enums.GameType;
import bubbling.server.domain.GameResult;
import bubbling.server.domain.User;

import java.util.List;

public class GameResultStore extends BaseStore<GameResult> {

    public GameResultStore() {
        super(GameResult::getId);
    }

    public List<GameResult> findByUserAndGameType(User user, GameType gameType) {
        return findAll()
                .stream()
                .filter(gr -> gr.getUser().equals(user))
                .filter(gr -> gr.getType() == gameType)
                .toList();
    }
}