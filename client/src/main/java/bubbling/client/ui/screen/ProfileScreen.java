package bubbling.client.ui.screen;

import bubbling.client.ui.dialog.CharacterPickerDialog;
import bubbling.client.ui.dialog.NicknameChangeDialog;
import bubbling.client.ui.dialog.PasswordChangeDialog;
import bubbling.client.ui.dialog.UiErrors;
import bubbling.client.ui.drawing.CharacterArt;
import bubbling.client.ui.model.CharacterChoice;
import bubbling.client.ui.model.ConversationMode;
import bubbling.client.ui.model.RoomView;
import bubbling.client.ui.model.UiData;
import bubbling.client.ui.model.UiFormats;
import bubbling.client.ui.model.UiSession;
import bubbling.client.ui.style.TabStrip;
import bubbling.common.dto.bubble.BubbleDto;
import bubbling.common.dto.game.GameResultDto;
import bubbling.common.dto.game.MyGameHistoryResponse;
import bubbling.common.dto.user.UserDto;
import bubbling.common.enums.BubbleStatus;
import bubbling.common.enums.GameType;
import bubbling.common.enums.ProfileCharacter;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Window;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import static bubbling.client.ui.style.Styles.*;

// 마이페이지 화면 (계정 정보 변경, 내 비눗방울 / 참여 방 이력, 미니게임 통계 / 기록 표시)
public final class ProfileScreen extends JPanel {
    private static final int MAX_CONTENT_WIDTH = 980;
    private static final Color ART_BG = color("eee7fb");
    private static final Color RANK_OTHER_BG = color("f1eef7");

    private enum ActivityTab {
        MY_BUBBLES("비눗방울 생성"),
        PARTICIPATED_CHATS("참여한 비눗방울");

        private final String label;

        ActivityTab(String label) {
            this.label = label;
        }
    }

    private final JPanel content = new JPanel() {
        @Override
        public Dimension getMaximumSize() {
            return new Dimension(MAX_CONTENT_WIDTH, super.getMaximumSize().height);
        }
    };
    private final UiSession session;
    private final Consumer<ProfileCharacter> saveProfile;
    private final Consumer<String> saveNickname;
    private final Consumer<RoomView> enterRoom;
    private final Runnable refreshData;

    private boolean signedIn;
    private String currentNickname = "";
    private ActivityTab activeActivityTab = ActivityTab.MY_BUBBLES;
    private GameType activeGameType = GameType.DINOSAUR_RUN;

    private final JLabel spaceTitle = title("나의 공간", 24);
    private final JLabel accountId = title("", 12);
    private final JLabel accountNickname = title("", 12);
    private final JLabel createdAt = title("", 12);

    private final TabStrip<ActivityTab> activityTabs = TabStrip.categoryTabs(
            FlowLayout.RIGHT, 6, 0, this::selectActivityTab);
    private final JPanel activityBody = column();

    private final TabStrip<GameType> gameTabs = TabStrip.categoryTabs(
            FlowLayout.RIGHT, 6, 0, this::selectGameType);
    private final JLabel maxScoreValue = title("—", 18);
    private final JLabel totalScoreValue = title("—", 18);
    private final JLabel averageScoreValue = title("—", 18);
    private final JPanel gameHistoryBody = column();

    public ProfileScreen(UiData data, Consumer<ProfileCharacter> saveProfile) {
        this(data, saveProfile, nickname -> {}, room -> {}, () -> {});
    }

    public ProfileScreen(UiData data,
                         Consumer<ProfileCharacter> saveProfile,
                         Consumer<RoomView> enterRoom,
                         Runnable refreshData) {
        this(data, saveProfile, nickname -> {}, enterRoom, refreshData);
    }

    public ProfileScreen(UiData data,
                         Consumer<ProfileCharacter> saveProfile,
                         Consumer<String> saveNickname,
                         Consumer<RoomView> enterRoom,
                         Runnable refreshData) {
        super(new BorderLayout());
        this.saveProfile = Objects.requireNonNull(saveProfile);
        this.saveNickname = Objects.requireNonNull(saveNickname);
        this.enterRoom = Objects.requireNonNull(enterRoom);
        this.refreshData = Objects.requireNonNull(refreshData);
        this.session = data.session();

        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setOpaque(false);
        setBackground(BG);
        pad(content, 32);

        append(content, createHeroCard(), 22);
        append(content, createActivityCard(), 22);
        append(content, createGameStatsCard(), 0);

        JPanel centered = new JPanel(new BorderLayout()) {
            @Override
            public void doLayout() {
                int width = Math.min(MAX_CONTENT_WIDTH, getWidth());
                content.setBounds((getWidth() - width) / 2, 0, width,
                        Math.max(content.getPreferredSize().height, getHeight()));
            }
        };
        centered.setOpaque(false);
        centered.add(content);
        add(scroll(centered));
        refresh();
    }

    private JPanel createHeroCard() {
        JPanel hero = card(Color.WHITE, 44);
        hero.setLayout(new BorderLayout(25, 0));
        pad(hero, 25);
        hero.setAlignmentX(Component.LEFT_ALIGNMENT);
        hero.setMaximumSize(new Dimension(Integer.MAX_VALUE, 210));
        hero.setPreferredSize(new Dimension(900, 210));

        JComponent art = new JComponent() {
            @Override
            protected void paintComponent(Graphics s) {
                Graphics2D g = graphics(s);
                g.setColor(ART_BG);
                g.fillRoundRect(0, 0, 130, 145, 50, 50);
                CharacterArt.paint(g, 20, 15, 1.25, session.character());
                g.dispose();
            }
        };
        art.setPreferredSize(new Dimension(140, 145));
        hero.add(art, BorderLayout.WEST);

        JPanel copy = column();
        append(copy, label("MY LITTLE SPACE", 11, PURPLE), 9);
        append(copy, spaceTitle, 9);
        append(copy, label("나만의 캐릭터와 함께 마음을 나눠요", 12, MUTED), 16);
        JPanel actions = panel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        actions.add(button("캐릭터 변경", false, this::characters));
        actions.add(Box.createHorizontalStrut(8));
        actions.add(button("닉네임 변경", false, this::changeNickname));
        actions.add(Box.createHorizontalStrut(8));
        actions.add(button("비밀번호 변경", false, this::changePassword));
        actions.setMaximumSize(new Dimension(Integer.MAX_VALUE, actions.getPreferredSize().height));
        append(copy, actions, 0);
        hero.add(copy);

        JPanel account = column();
        account.setPreferredSize(new Dimension(260, 140));
        account.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 1, 0, 0, LINE),
                BorderFactory.createEmptyBorder(12, 20, 0, 0)));
        setAccount(null);
        append(account, accountRow("계정 아이디", accountId), 16);
        append(account, accountRow("계정 닉네임", accountNickname), 16);
        append(account, accountRow("가입일", createdAt), 0);
        hero.add(account, BorderLayout.EAST);
        return hero;
    }

    private JPanel createActivityCard() {
        for (ActivityTab tab : ActivityTab.values()) {
            activityTabs.add(tab, tab.label);
        }
        JButton refreshBtn = refreshButton(() -> {
            if (signedIn) {
                refreshData.run();
            }
        });
        activityTabs.panel().add(refreshBtn);
        JPanel section = createSectionCard("나의 활동 이력",
                "내가 만든 비눗방울과 참여한 다른 사용자의 채팅방 이력을 확인해요.", activityTabs.panel());
        activityBody.setAlignmentX(Component.LEFT_ALIGNMENT);
        section.add(activityBody);
        return section;
    }

    private JPanel createGameStatsCard() {
        gameTabs.add(GameType.DINOSAUR_RUN, "공룡 달리기");
        gameTabs.add(GameType.CATCH_FAVORITE, "좋아하는 아이템 잡기");
        JPanel section = createSectionCard("내 게임 기록",
                "미니게임별 최고·누적·평균 점수와 최근 플레이 기록을 확인해요.", gameTabs.panel());

        JPanel metrics = panel(new GridLayout(1, 3, 12, 0));
        metrics.setAlignmentX(Component.LEFT_ALIGNMENT);
        metrics.add(createMetricTile("최고 점수", maxScoreValue));
        metrics.add(createMetricTile("누적 점수", totalScoreValue));
        metrics.add(createMetricTile("평균 점수", averageScoreValue));
        metrics.setMaximumSize(new Dimension(Integer.MAX_VALUE, 82));
        append(section, metrics, 16);

        gameHistoryBody.setAlignmentX(Component.LEFT_ALIGNMENT);
        section.add(gameHistoryBody);
        return section;
    }

    private static JPanel createSectionCard(String heading, String subtitle, JComponent trailing) {
        JPanel section = card(Color.WHITE, 32);
        section.setLayout(new BoxLayout(section, BoxLayout.Y_AXIS));
        pad(section, 24);
        section.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel header = panel(new BorderLayout(12, 0));
        header.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel headerCopy = column();
        append(headerCopy, title(heading, 17), 3);
        append(headerCopy, label(subtitle, 11, MUTED), 0);
        header.add(headerCopy, BorderLayout.WEST);
        header.add(trailing, BorderLayout.EAST);
        header.setMaximumSize(new Dimension(Integer.MAX_VALUE, header.getPreferredSize().height));
        append(section, header, 16);
        return section;
    }

    private static JPanel createMetricTile(String caption, JLabel valueLabel) {
        JPanel tile = card(SOFT, 18, false);
        tile.setLayout(new BoxLayout(tile, BoxLayout.Y_AXIS));
        pad(tile, 14);
        append(tile, label(caption, 11, SUBTLE), 6);
        valueLabel.setForeground(PURPLE);
        append(tile, valueLabel, 0);
        return tile;
    }

    public void setAccount(UserDto user) {
        signedIn = user != null;
        currentNickname = user == null || user.nickname() == null ? "" : user.nickname();
        spaceTitle.setText(user == null ? "나의 공간" : user.nickname() + "님의 공간");
        accountId.setText(user == null ? "—" : user.loginId());
        accountNickname.setText(user == null ? "—" : user.nickname());
        accountId.setToolTipText(user == null ? null : user.loginId());
        accountNickname.setToolTipText(user == null ? null : user.nickname());
        createdAt.setText(user == null ? "—" : UiFormats.formatKoreanDate(user.createdAt()));
        refresh();
    }

    public void refresh() {
        activityTabs.select(activeActivityTab);
        gameTabs.select(activeGameType);
        rebuildActivityBody();
        rebuildGameBody();
        revalidate();
        repaint();
    }

    private void selectActivityTab(ActivityTab tab) {
        if (tab == null) return;
        activeActivityTab = tab;
        refresh();
    }

    // 게임 탭 전환 시 통계가 아직 없으면 서버에 내 게임 기록 요청
    private void selectGameType(GameType gameType) {
        if (gameType == null) return;
        activeGameType = gameType;
        if (signedIn && session.myGameStatistics(gameType) == null) {
            session.requestMyGameStatistics(gameType);
        }
        refresh();
    }

    // 내가 만든 비눗방울 또는 참여한 다른 사용자의 방 목록으로 활동 이력 본문 재구성
    private void rebuildActivityBody() {
        activityBody.removeAll();
        if (activeActivityTab == ActivityTab.MY_BUBBLES) {
            List<BubbleDto> myBubbles = session.myBubbles();
            if (myBubbles.isEmpty()) {
                appendEmptyRow(activityBody, "아직 생성한 비눗방울이 없어요.");
            } else {
                for (int i = 0; i < myBubbles.size(); i++) {
                    append(activityBody, createMyBubbleRow(myBubbles.get(i)), i < myBubbles.size() - 1 ? 8 : 0);
                }
            }
        } else {
            List<UiSession.Room> participated = session.participatedOtherRooms();
            if (participated.isEmpty()) {
                appendEmptyRow(activityBody, "아직 참여한 다른 사용자의 채팅방이 없어요.");
            } else {
                for (int i = 0; i < participated.size(); i++) {
                    append(activityBody, createParticipatedRoomRow(participated.get(i)), i < participated.size() - 1 ? 8 : 0);
                }
            }
        }
    }

    private JPanel createMyBubbleRow(BubbleDto bubble) {
        UiSession.Room linkedRoom = session.room(bubble.bubbleId());
        boolean ended = linkedRoom != null && linkedRoom.ended;
        boolean activeExpired = linkedRoom != null && !linkedRoom.ended
                && (bubble.status() != BubbleStatus.ALIVE || session.expired(linkedRoom));
        String statusText = UiFormats.bubbleStatus(bubble.status(), ended, activeExpired);
        Color statusColor = ended || (!activeExpired && bubble.status() != BubbleStatus.ALIVE) ? MUTED : PURPLE;
        String categoryText = bubble.category() == null ? "" : " · " + bubble.category().getLabel();
        String modeText = bubble.method() == null ? "" : " · " + ConversationMode.fromMethod(bubble.method()).label();
        String openText = bubble.isOpen() ? " · 공개" : " · 비공개";
        String createdLabel = UiFormats.formatDateTime(bubble.createdAt(), UiFormats.DATE_TIME);
        String meta = bubble.currentMemberCnt() + " / " + bubble.maxMemberCnt() + "명 · 공감 " + bubble.reactionCount()
                + (createdLabel.isEmpty() ? "" : " · 생성 " + createdLabel);
        return createActivityRow(statusText + categoryText + modeText + openText, statusColor,
                bubble.title(), meta, linkedRoom, false);
    }

    private JPanel createParticipatedRoomRow(UiSession.Room room) {
        String statusText = UiFormats.roomStatus(room.ended, session.expired(room));
        Color statusColor = room.ended ? MUTED : PURPLE;
        String categoryText = room.view.category() == null ? "" : " · " + room.view.category();
        String modeText = room.view.mode() == null ? "" : " · " + room.view.mode();
        String meta = room.people + " / " + room.view.capacity() + "명 · 공감 " + room.reactionCount;
        return createActivityRow(statusText + categoryText + modeText, statusColor,
                room.view.title(), meta, room, true);
    }

    private JPanel createActivityRow(String statusLine, Color statusColor, String roomTitle,
                                     String metaLine, UiSession.Room targetRoom, boolean alwaysShowAction) {
        JPanel row = card(SURFACE, 18);
        row.setLayout(new BorderLayout(12, 0));
        pad(row, 14);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel copy = column();
        append(copy, label(statusLine, 11, statusColor), 4);
        append(copy, title(roomTitle, 14), 4);
        append(copy, label(metaLine, 11, SUBTLE), 0);
        row.add(copy, BorderLayout.CENTER);

        if (targetRoom != null && (alwaysShowAction || session.canOpen(targetRoom))) {
            JButton enterBtn = button(targetRoom.ended ? "기록 보기" : "대화로 이동", false,
                    () -> UiErrors.perform(this, () -> enterRoom.accept(targetRoom.view)));
            enterBtn.setEnabled(session.canOpen(targetRoom));
            JPanel east = panel(new FlowLayout(FlowLayout.RIGHT, 0, 6));
            east.add(enterBtn);
            row.add(east, BorderLayout.EAST);
        }
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    // 선택된 게임의 최고 / 누적 / 평균 점수 및 최근 기록 내림차순 표시
    private void rebuildGameBody() {
        gameHistoryBody.removeAll();
        MyGameHistoryResponse stats = session.myGameStatistics(activeGameType);
        if (stats == null) {
            maxScoreValue.setText("—");
            totalScoreValue.setText("—");
            averageScoreValue.setText("—");
            appendEmptyRow(gameHistoryBody, signedIn ? "게임 기록을 불러오는 중이에요..." : "아직 플레이 기록이 없어요.");
            return;
        }
        maxScoreValue.setText(stats.maxScore() + "점");
        totalScoreValue.setText(stats.totalScore() + "점");
        averageScoreValue.setText(UiFormats.formatAverageScore(stats.averageScore()));

        List<GameResultDto> history = stats.history() == null ? List.of() : stats.history().stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparingInt(GameResultDto::score).reversed()
                        .thenComparing(GameResultDto::createdAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        if (history.isEmpty()) {
            appendEmptyRow(gameHistoryBody, "아직 플레이 기록이 없어요.");
            return;
        }
        for (int i = 0; i < history.size(); i++) {
            append(gameHistoryBody, createGameHistoryRow(i + 1, history.get(i)), i < history.size() - 1 ? 6 : 0);
        }
    }

    private static JPanel createGameHistoryRow(int rank, GameResultDto entry) {
        JPanel row = card(SURFACE, 16);
        row.setLayout(new BorderLayout(12, 0));
        pad(row, 12);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel left = panel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        String rankLabel = rank == 1 ? "최고 기록" : rank + "등";
        left.add(rankBadge(rank, rankLabel, RANK_OTHER_BG, 11, 12, new Insets(3, 9, 3, 9), null));
        String timeText = UiFormats.formatDateTime(entry.createdAt(), UiFormats.DATE_TIME);
        if (!timeText.isEmpty()) {
            left.add(label(timeText, 12, COPY));
        }
        row.add(left, BorderLayout.WEST);

        JLabel scoreLabel = title(entry.score() + "점", 13);
        scoreLabel.setForeground(PURPLE);
        JPanel east = panel(new GridBagLayout());
        east.add(scoreLabel);
        row.add(east, BorderLayout.EAST);

        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    private static void appendEmptyRow(JPanel container, String message) {
        append(container, placeholderCard(message, SURFACE, MUTED, 18, 0, null, false), 0);
    }

    private static JPanel accountRow(String name, JLabel value) {
        JPanel row = panel(new BorderLayout(12, 0));
        JLabel key = label(name, 11, MUTED);
        key.setPreferredSize(new Dimension(76, key.getPreferredSize().height));
        key.setLabelFor(value);
        row.add(key, BorderLayout.WEST);
        row.add(value, BorderLayout.CENTER);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    private void characters() {
        Window owner = SwingUtilities.getWindowAncestor(this);
        new CharacterPickerDialog(owner, session.character(), signedIn,
                value -> saveProfile.accept(CharacterChoice.at(value).profile())).setVisible(true);
    }

    private void changeNickname() {
        Window owner = SwingUtilities.getWindowAncestor(this);
        new NicknameChangeDialog(owner, currentNickname, signedIn, saveNickname).setVisible(true);
    }

    private void changePassword() {
        Window owner = SwingUtilities.getWindowAncestor(this);
        new PasswordChangeDialog(owner, signedIn, session).setVisible(true);
    }
}
