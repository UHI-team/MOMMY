package mommy.client.game;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.IOException;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSlider;

/**
 * 손맛 조정 화면(Swing): 값 하나당 JSlider 한 줄. 슬라이더를 움직이면 바로 Tuning 에 넣고,
 * 게임 루프가 다음 원본 프레임(1/30 초 뒤)부터 그 값으로 계산한다. 게임을 끄지 않고 바로 느껴 볼 수 있다.
 * 기본값은 원본 griffpatch "Getting Over It v1.4" (https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0)
 * 블록에 적힌 숫자다(망치 최대 길이만 12주차에 102 → 77 px 로 줄임). 이름 옆 괄호는 그 숫자가 있는 원본 블록.
 *
 *   ┌ 망치 ──────────────────────────────────────────────────────┐
 *   │ 망치 따라가기 (tick)   [────●──────]  0.40  (원본 0.40)          │
 *   │   매 프레임 망치가 마우스 목표까지 남은 거리의 몇 %를 ...         │
 *   │ 망치 최대 길이 (Extent) [───●───]  77 px  (기본 77 px, 원본 102 px) │
 *   └────────────────────────────────────────────────────────────┘
 *   빠른 설정: [기본값 (망치 77 px)] [원본 그대로 (망치 102 px)]   [저장] [값 복사]
 *
 * 창(TuningWindow)과 분리해 두어서 화면 없이도 테스트에서 그려 볼 수 있다.
 *
 * 담당: 게임플레이팀(조작)
 */
public class TuningPanel extends JPanel {

    private static final Color CHANGED = new Color(0xc0392b);
    private static final Color HELP = new Color(0x777777);

    private final Tuning tuning;
    private final Map<Tuning.Param, JSlider> sliders = new EnumMap<>(Tuning.Param.class);
    private final Map<Tuning.Param, JLabel> valueLabels = new EnumMap<>(Tuning.Param.class);
    private final JLabel status = new JLabel(" ");
    /** refresh() 중에 슬라이더가 값을 다시 쓰지 않게 막는 표시 */
    private boolean refreshing;

    public TuningPanel(Tuning tuning) {
        this.tuning = tuning;
        setLayout(new BorderLayout());

        JPanel groups = new JPanel();
        groups.setLayout(new BoxLayout(groups, BoxLayout.Y_AXIS));
        groups.setBorder(BorderFactory.createEmptyBorder(8, 8, 4, 8));

        JLabel intro = new JLabel("<html>슬라이더를 움직이면 바로 적용됩니다. 게임 창을 클릭하고 직접 올라 보세요.<br>"
                + "기본값은 원본(griffpatch Getting Over It v1.4) 숫자 그대로이고, 망치 최대 길이만 102 → 77 px 로 줄였습니다. "
                + "<font color='#c0392b'>빨간 값</font>은 기본값과 다른 값입니다.<br>"
                + "단위: px = 원본 화면 1 픽셀(1/40 m), 프레임 = 1/30 초</html>");
        intro.setBorder(BorderFactory.createEmptyBorder(0, 2, 6, 2));
        intro.setAlignmentX(LEFT_ALIGNMENT);
        groups.add(intro);

        // 그룹(망치·몸통·세계)마다 테두리 상자 하나
        Map<String, JPanel> boxes = new LinkedHashMap<>();
        for (Tuning.Param p : Tuning.Param.values()) {
            JPanel box = boxes.computeIfAbsent(p.group, g -> {
                JPanel b = new JPanel(new GridBagLayout());
                b.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createTitledBorder(g),
                        BorderFactory.createEmptyBorder(2, 4, 4, 4)));
                b.setAlignmentX(LEFT_ALIGNMENT);
                return b;
            });
            addRow(box, p, box.getComponentCount() / 4);
        }
        // 빠른 설정: 묶어 둔 값으로 한 번에 바꿔서 손맛을 비교해 본다
        JPanel presets = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        presets.setBorder(BorderFactory.createTitledBorder("빠른 설정"));
        presets.setAlignmentX(LEFT_ALIGNMENT);
        for (Tuning.Preset preset : Tuning.Preset.values()) {
            JButton b = new JButton(preset.label);
            b.addActionListener(e -> {
                tuning.applyPreset(preset);
                refresh();
                status.setText("'" + preset.label + "' 으로 바꿨습니다 (저장해야 다음에도 유지)");
            });
            presets.add(b);
        }
        groups.add(presets, 1);

        for (JPanel box : boxes.values()) groups.add(box);
        add(groups, BorderLayout.CENTER);

        JButton save = new JButton("저장");
        save.addActionListener(e -> {
            try {
                tuning.save(Tuning.defaultFile());
                status.setText("저장함: " + Tuning.defaultFile() + " (다음 실행 때 자동으로 불러옴)");
            } catch (IOException ex) {
                status.setText("저장 실패: " + ex.getMessage());
            }
        });
        JButton copy = new JButton("값 복사");
        copy.setToolTipText("지금 값들을 글자로 복사합니다. 붙여 넣어 공유하거나 코드 기본값으로 옮길 때 씁니다");
        copy.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(tuning.toText()), null);
            status.setText("값을 클립보드에 복사했습니다");
        });

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        buttons.add(save);
        buttons.add(copy);
        status.setForeground(HELP);
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setBorder(BorderFactory.createEmptyBorder(0, 8, 8, 8));
        bottom.add(buttons, BorderLayout.NORTH);
        bottom.add(status, BorderLayout.SOUTH);
        add(bottom, BorderLayout.SOUTH);

        refresh();
    }

    /** 그룹 상자에 한 줄 추가: 이름 | 슬라이더 | 지금 값 | 기본값, 그 아래 설명 */
    private void addRow(JPanel box, Tuning.Param p, int row) {
        int steps = (int) Math.round((p.max - p.min) / p.step);
        JSlider slider = new JSlider(0, steps, 0);
        slider.setPreferredSize(new Dimension(220, slider.getPreferredSize().height));
        slider.setToolTipText(p.help);
        slider.addChangeListener(e -> {
            if (refreshing) return;
            tuning.set(p, p.min + slider.getValue() * p.step);
            showValue(p);
        });

        JLabel name = new JLabel(p.label);
        name.setToolTipText(p.help);
        name.setFont(name.getFont().deriveFont(Font.BOLD));
        // 빈 글자로 크기를 재면 높이가 0 이 되어 안 보이므로, 가장 긴 값을 넣고 잰다
        JLabel value = new JLabel(p.format(p.max));
        value.setFont(value.getFont().deriveFont(Font.BOLD));
        value.setPreferredSize(new Dimension(Math.max(80, value.getPreferredSize().width + 8),
                value.getPreferredSize().height));
        JLabel def = new JLabel(p.defaultNote());
        def.setForeground(HELP);
        JLabel help = new JLabel(p.help);
        help.setForeground(HELP);
        help.setFont(help.getFont().deriveFont(help.getFont().getSize2D() - 1f));

        GridBagConstraints c = new GridBagConstraints();
        c.gridy = row * 2;
        c.insets = new Insets(4, 2, 0, 6);
        c.anchor = GridBagConstraints.WEST;
        c.gridx = 0;
        c.ipadx = 0;
        name.setPreferredSize(new Dimension(Math.max(150, name.getPreferredSize().width + 6),
                name.getPreferredSize().height));
        box.add(name, c);
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        box.add(slider, c);
        c.gridx = 2;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        box.add(value, c);
        c.gridx = 3;
        box.add(def, c);

        c.gridy = row * 2 + 1;
        c.gridx = 0;
        c.gridwidth = 4;
        c.insets = new Insets(0, 12, 2, 6);
        box.add(help, c);

        sliders.put(p, slider);
        valueLabels.put(p, value);
    }

    /** Tuning 의 지금 값으로 슬라이더·숫자를 다시 맞춘다 (기본값으로 돌리거나 불러온 뒤) */
    public void refresh() {
        refreshing = true;
        try {
            for (Tuning.Param p : Tuning.Param.values()) {
                sliders.get(p).setValue((int) Math.round((tuning.get(p) - p.min) / p.step));
                showValue(p);
            }
        } finally {
            refreshing = false;
        }
    }

    private void showValue(Tuning.Param p) {
        double v = tuning.get(p);
        JLabel label = valueLabels.get(p);
        label.setText(p.format(v));
        boolean changed = Math.abs(v - p.defaultValue) > p.step / 2;
        label.setForeground(changed ? CHANGED : getForeground());
        label.setFont(label.getFont().deriveFont(changed ? Font.BOLD : Font.PLAIN));
    }

    /** 테스트용: 슬라이더를 움직인 것처럼 값 바꾸기 */
    void moveSlider(Tuning.Param p, double value) {
        sliders.get(p).setValue((int) Math.round((p.clamp(value) - p.min) / p.step));
    }
}
