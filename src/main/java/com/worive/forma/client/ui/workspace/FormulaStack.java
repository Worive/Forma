package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.worive.forma.common.core.Expression;

/** The stack is the final expression itself. Earlier assignments and slider offsets stay intact. */
record FormulaStack(String prefix, String base, String suffix, List<Step> steps) {

    enum Operation {

        UNION("Union", "||", "Add positions that pass the test"),
        CUT("Cut", "&&!", "Remove positions that pass the test"),
        KEEP("Keep", "&&", "Keep only positions that pass the test");

        final String label;
        final String operator;
        final String help;

        String pausePrefix() {
            return this == KEEP ? " (1||" : " (0&&";
        }

        Operation(String label, String operator, String help) {
            this.label = label;
            this.operator = operator;
            this.help = help;
        }
    }

    record Step(Operation operation, String test, boolean enabled) {

        String apply(String left) {
            // Short-circuit a paused test with the neutral value for this operation.
            String right = "(" + test + ")";
            if (!enabled) right = operation.pausePrefix() + right + ")";
            return "(" + left + ")" + operation.operator + right;
        }

        Step toggle() {
            return new Step(operation, test, !enabled);
        }
    }

    /** Read only complete, fully grouped operations. Anything else stays editable as the base. */
    static FormulaStack read(String source) {
        int end = source.length();
        while (end > 0 && Character.isWhitespace(source.charAt(end - 1))) end--;
        if (end > 0 && source.charAt(end - 1) == ';') end--;
        int start = source.lastIndexOf(';', end - 1) + 1;
        String base = source.substring(start, end);
        List<Step> steps = new ArrayList<>();
        while (base.startsWith("(") && base.endsWith(")")) {
            int split = closing(base) + 1;
            if (split <= 1 || split >= base.length()) break;
            Step step = readStep(base.substring(split));
            if (step == null) break;
            steps.add(step);
            base = base.substring(1, split - 1);
        }
        Collections.reverse(steps);
        return new FormulaStack(source.substring(0, start), base, source.substring(end), List.copyOf(steps));
    }

    private static Step readStep(String right) {
        for (Operation op : Operation.values()) {
            if (!right.startsWith(op.operator)) continue;
            String group = right.substring(op.operator.length());
            boolean paused = group.startsWith(op.pausePrefix() + "(");
            if (paused) group = group.substring(
                op.pausePrefix()
                    .length(),
                group.length() - 1);
            if (group.startsWith("(") && closing(group) == group.length() - 1)
                return new Step(op, group.substring(1, group.length() - 1), !paused);
        }
        return null;
    }

    private static int closing(String text) {
        int depth = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '(') depth++;
            if (c == ')' && --depth == 0) return i;
        }
        return -1;
    }

    /** Each enclosing operation contributes one opening parenthesis before the base. */
    int baseStart() {
        return prefix.length() + steps.size();
    }

    String edit(int index, Step step) {
        List<Step> next = new ArrayList<>(steps);
        if (step == null) next.remove(index);
        else if (index < 0) next.add(step);
        else next.set(index, step);
        return compose(next);
    }

    String move(int index, int delta) {
        List<Step> next = new ArrayList<>(steps);
        Collections.swap(next, index, index + delta);
        return compose(next);
    }

    private String compose(List<Step> next) {
        String result = base;
        for (Step step : next) result = step.apply(result);
        return prefix + result + suffix;
    }

    String problem(int index, Step step) {
        String test = step.test;
        if (test.trim()
            .isEmpty()) return "Enter a test such as y >= 0";
        if (test.indexOf(';') >= 0 || closing("(" + test + ")") != test.length() + 1)
            return "Use one test with balanced parentheses";
        String source = edit(index, step);
        if (source.length() > Expression.MAX_LENGTH)
            return "Shorten the formula to fit " + Expression.MAX_LENGTH + " characters";
        try {
            Expression.compile(source);
            return "";
        } catch (Expression.SyntaxError error) {
            if (error.column <= prefix.length() + base.length() + 1)
                return "End the formula with a valid test after any assignments";
            return error.getMessage();
        }
    }
}
