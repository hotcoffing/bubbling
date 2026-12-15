package bubbling.client.ui.frame;

import bubbling.client.LiveSession;
import bubbling.client.config.ClientConfig;
import bubbling.client.ui.ApplicationView;
import bubbling.client.ui.model.UiData;
import javax.swing.*;
import java.awt.*;

// 클라이언트 메인 윈도우 프레임 (전역 스타일 적용 및 ApplicationView 루트 마운트)
public class MainFrame extends JFrame {
    final private ClientConfig cc;
    public MainFrame(ClientConfig cc, UiData data, LiveSession live) {
        bubbling.client.ui.style.Styles.install();
        this.cc = cc;
        setTitle("Bubbling");
        setIconImages(bubbling.client.ui.style.Styles.appIcons());
        setSize(cc.getWidth(), cc.getHeight());
        setMinimumSize(new Dimension(cc.getMinWidth(), cc.getMinHeight()));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setContentPane(new ApplicationView(data, live));
    }
}
