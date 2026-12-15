package bubbling.client.ui.game;

import bubbling.client.ui.drawing.CharacterArt;
import bubbling.client.ui.model.CharacterChoice;
import bubbling.client.ui.model.UiFormats;
import bubbling.client.ui.model.UiSession;
import bubbling.client.ui.style.TabStrip;
import bubbling.client.ui.style.UiButtons;
import bubbling.common.dto.game.GameRankingData;
import bubbling.common.dto.game.GameRankingResponse;
import bubbling.common.enums.GameRankingType;
import bubbling.common.enums.GameType;
import bubbling.common.enums.ProfileCharacter;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import static bubbling.client.ui.style.Styles.*;

// 미니게임별 최고 / 누적 / 평균 점수 랭킹 및 내 순위 배너를 조회해 표시하는 화면
public final class GameRankingPanel extends JPanel {
    private static final int REQUEST_LIMIT = 1000;
    private static final int MAX_VISIBLE_ROWS = 50;

    private final UiSession session;
    private final Consumer<GameType> onStartGame;
    private final TabStrip<GameType> gameTabStrip;
    private final TabStrip<GameRankingType> rankingTabStrip;

    private final JLabel mySummaryTitle = title("내 기록", 13);
    private final JLabel mySummaryDetail = label("랭킹을 불러오는 중이에요...", 12, COPY);
    private final JLabel aggregateAtLabel = label("", 11, SUBTLE);
    private final JPanel myCharacterBadge;
    private final JPanel listBody = column();

    private GameType activeGame = GameType.DINOSAUR_RUN;
    private GameRankingType activeRankingType = GameRankingType.MAX;

    public GameRankingPanel(UiSession session,
                            Runnable onBackToLobby,
                            Consumer<GameType> onStartGame,
                            Runnable onCloseWindow) {
        super(new BorderLayout(0, 14));
        this.session = Objects.requireNonNull(session);
        this.onStartGame = Objects.requireNonNull(onStartGame);
        this.myCharacterBadge = CharacterArt.avatarPanel(38, 44, 3, 2, 0.42, this.session::character);
        setBackground(BG);
        pad(this, 24);

        JPanel top = panel(new BorderLayout(0, 12));
        top.add(GameView.header("게임 랭킹",
                "게임별 최고·누적·평균 순위와 내 기록을 확인해 보세요.", onCloseWindow), BorderLayout.NORTH);

        JPanel filterBar = panel(new BorderLayout());
        gameTabStrip = TabStrip.categoryTabs(FlowLayout.LEFT, 6, 0, this::selectGame)
                .add(GameType.DINOSAUR_RUN, "공룡 달리기")
                .add(GameType.CATCH_FAVORITE, "좋아하는 아이템 잡기");

        rankingTabStrip = TabStrip.categoryTabs(FlowLayout.RIGHT, 6, 0, this::selectRankingType)
                .add(GameRankingType.MAX, "최고 점수")
                .add(GameRankingType.SUM, "누적 점수")
                .add(GameRankingType.AVERAGE, "평균 점수");

        filterBar.add(gameTabStrip.panel(), BorderLayout.WEST);
        filterBar.add(rankingTabStrip.panel(), BorderLayout.EAST);
        top.add(filterBar, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        JPanel center = panel(new BorderLayout(0, 12));
        JPanel myBanner = card(SOFT, 20, false);
        myBanner.setLayout(new BorderLayout(12, 0));
        pad(myBanner, 12);
        JPanel myLeft = panel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        myLeft.add(myCharacterBadge);
        JPanel myCopy = column();
        append(myCopy, mySummaryTitle, 2);
        append(myCopy, mySummaryDetail, 0);
        myLeft.add(myCopy);
        myBanner.add(myLeft, BorderLayout.WEST);
        JPanel myRight = panel(new GridBagLayout());
        JPanel myRightActions = panel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        myRightActions.add(aggregateAtLabel);
        myRightActions.add(refreshButton(this::requestCurrentRanking));
        myRight.add(myRightActions);
        myBanner.add(myRight, BorderLayout.EAST);
        center.add(myBanner, BorderLayout.NORTH);

        listBody.setBorder(BorderFactory.createEmptyBorder(2, 0, 8, 0));
        center.add(scroll(listBody), BorderLayout.CENTER);
        add(center, BorderLayout.CENTER);

        JButton playButton = UiButtons.gradient("이 게임 시작하기", 148, 40, () -> this.onStartGame.accept(activeGame));
        add(GameView.footer(null, button("뒤로 가기", false, onBackToLobby), playButton), BorderLayout.SOUTH);

        updateTabSelection();
    }

    public void open(GameType focusGame) {
        activeGame = focusGame == null ? GameType.DINOSAUR_RUN : focusGame;
        updateTabSelection();
        requestCurrentRanking();
    }

    public GameType activeGame() {
        return activeGame;
    }

    public GameRankingType activeRankingType() {
        return activeRankingType;
    }

    // 선택된 게임과 정렬 기준(MAX/SUM/AVERAGE)으로 서버 랭킹 조회 요청
    public void requestCurrentRanking() {
        showLoadingState();
        session.requestGameRanking(activeRankingType, activeGame, REQUEST_LIMIT);
    }

    // 서버 응답이 현재 활성 탭과 일치할 때 내 순위 배너와 상위 랭킹 행 목록 갱신
    public void applyRanking(GameType gameType, GameRankingResponse response) {
        if (gameType != activeGame || response == null || response.rankingType() != activeRankingType) {
            return;
        }
        myCharacterBadge.repaint();
        mySummaryTitle.setText("내 기록 · " + metricLabel(activeRankingType));
        aggregateAtLabel.setText(UiFormats.formatDateTime(
                response.aggregateAt(), UiFormats.SHORT_DATE_TIME, " 기준"));

        List<GameRankingData> rankings = response.rankings() == null ? List.of() : response.rankings();
        String myUserId = session.currentUserId();
        GameRankingData mine = findMine(rankings, myUserId);
        if (mine == null) {
            mySummaryDetail.setText("아직 등록된 내 기록이 없어요.");
        } else {
            mySummaryDetail.setText(mine.rank() + "위 · " + mine.score() + "점");
        }

        listBody.removeAll();
        if (rankings.isEmpty()) {
            listBody.add(placeholderCard("아직 등록된 기록이 없어요. 첫 번째 기록을 남겨보세요!",
                    Color.WHITE, SUBTLE, 20, 90, null, true));
        } else {
            int limit = Math.min(MAX_VISIBLE_ROWS, rankings.size());
            for (int i = 0; i < limit; i++) {
                GameRankingData entry = rankings.get(i);
                boolean isMine = myUserId != null && entry.user() != null && myUserId.equals(entry.user().id());
                JPanel row = createRankingRow(entry, isMine);
                append(listBody, row, i < limit - 1 ? 8 : 0);
            }
        }
        listBody.revalidate();
        listBody.repaint();
    }

    private void selectGame(GameType gameType) {
        if (gameType == null) return;
        activeGame = gameType;
        updateTabSelection();
        requestCurrentRanking();
    }

    private void selectRankingType(GameRankingType rankingType) {
        if (rankingType == null) return;
        activeRankingType = rankingType;
        updateTabSelection();
        requestCurrentRanking();
    }

    private void updateTabSelection() {
        gameTabStrip.select(activeGame);
        rankingTabStrip.select(activeRankingType);
    }

    private void showLoadingState() {
        myCharacterBadge.repaint();
        mySummaryTitle.setText("내 기록 · " + metricLabel(activeRankingType));
        mySummaryDetail.setText("랭킹을 불러오는 중이에요...");
        aggregateAtLabel.setText("");
        listBody.removeAll();
        listBody.add(placeholderCard("랭킹 정보를 조회하고 있어요...", Color.WHITE, SUBTLE, 20, 90, null, true));
        listBody.revalidate();
        listBody.repaint();
    }

    private JPanel createRankingRow(GameRankingData entry, boolean isMine) {
        JPanel row = card(isMine ? SOFT : Color.WHITE, 18, true);
        row.setLayout(new BorderLayout(12, 0));
        row.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 16));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));

        JPanel left = panel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        left.add(rankBadge(entry.rank(), Integer.toString(entry.rank()), SURFACE, 12, 14, null,
                new Dimension(32, 32)));

        ProfileCharacter profile = entry.user() == null ? null : entry.user().profile();
        int charIndex = CharacterChoice.indexOf(profile);
        left.add(CharacterArt.avatarPanel(34, 42, 2, 2, 0.39, charIndex));

        String rawName = entry.user() == null || entry.user().nickname() == null || entry.user().nickname().isBlank()
                ? "알 수 없음" : entry.user().nickname();
        String displayName = isMine ? rawName + " (나)" : rawName;
        JPanel userCopy = column();
        JLabel nameLabel = title(displayName, 13);
        if (isMine) {
            nameLabel.setForeground(PURPLE);
        }
        append(userCopy, nameLabel, 2);
        String createdLabel = UiFormats.formatDateTime(entry.createdAt(), UiFormats.SHORT_DATE_TIME);
        if (!createdLabel.isEmpty()) {
            append(userCopy, label(createdLabel, 10, SUBTLE), 0);
        }
        left.add(userCopy);
        row.add(left, BorderLayout.WEST);

        JLabel scoreText = title(entry.score() + "점", 15);
        scoreText.setForeground(entry.rank() == 1 || isMine ? PURPLE : INK);
        row.add(scoreText, BorderLayout.EAST);
        return row;
    }

    private static GameRankingData findMine(List<GameRankingData> rankings, String myUserId) {
        if (myUserId == null || rankings == null) return null;
        for (GameRankingData entry : rankings) {
            if (entry != null && entry.user() != null && myUserId.equals(entry.user().id())) {
                return entry;
            }
        }
        return null;
    }

    private static String metricLabel(GameRankingType rankingType) {
        if (rankingType == null) return "최고 점수";
        return switch (rankingType) {
            case MAX -> "최고 점수";
            case SUM -> "누적 점수";
            case AVERAGE -> "평균 점수";
        };
    }
}
