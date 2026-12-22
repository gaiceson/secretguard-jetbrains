package com.ohtoson.secretguard;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextArea;
import com.ohtoson.secretguard.core.Types;
import org.jetbrains.annotations.Nullable;

import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.UIManager;
import java.awt.Dimension;
import java.awt.Font;
import java.util.List;

/** Simple read-only list of masked findings (workspace / staged / file scans). */
public class FindingsDialog extends DialogWrapper {
    private final String body;

    public FindingsDialog(@Nullable Project project, String title, String header, List<Types.WorkspaceFinding> findings) {
        super(project, true);
        setTitle(title);
        StringBuilder sb = new StringBuilder(header).append("\n\n");
        for (Types.WorkspaceFinding f : findings) {
            sb.append(f.path).append(':').append(f.line).append(':').append(f.column)
                    .append("  [").append(f.severity.toUpperCase()).append("] ")
                    .append(f.ruleName).append(" (").append(f.ruleId).append(")  ")
                    .append(f.preview).append('\n');
        }
        sb.append("\nOnly masked previews are shown - raw secrets are never displayed or written to reports.");
        this.body = sb.toString();
        init();
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        JBTextArea area = new JBTextArea(body);
        area.setEditable(false);
        area.setLineWrap(false);
        try {
            int size = UIManager.getFont("Label.font").getSize();
            area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, size));
        } catch (RuntimeException ignored) {
            // keep default font
        }
        JBScrollPane scroll = new JBScrollPane(area);
        scroll.setPreferredSize(new Dimension(820, 440));
        return scroll;
    }

    @Override
    protected Action[] createActions() {
        return new Action[]{getOKAction()};
    }
}
