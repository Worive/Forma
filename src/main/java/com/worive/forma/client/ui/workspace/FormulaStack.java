package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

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

    record Step(Operation operation, String test, boolean enabled, String name) {

        Step(Operation operation, String test, boolean enabled) {
            this(operation, test, enabled, "");
        }

        String apply(String left) {
            // Short-circuit a paused test with the neutral value for this operation.
            String right = "(" + test + ")";
            if (!enabled) right = operation.pausePrefix() + right + ")";
            return "(" + left + ")" + operation.operator + right;
        }

        Step toggle() {
            return new Step(operation, test, !enabled, name);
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
        while (true) {
            // A named result ends one statement and starts the next as its left input.
            String name = "";
            String body = base;
            int previous = start;
            if (start > 0 && identifier(base)) {
                previous = source.lastIndexOf(';', start - 2) + 1;
                if (!source.startsWith(base + "=", previous) || declared(source.substring(0, previous), base)) break;
                name = base;
                body = source.substring(previous + name.length() + 1, start - 1);
            }
            if (!body.startsWith("(") || !body.endsWith(")")) break;
            int split = closing(body) + 1;
            if (split <= 1 || split >= body.length()) break;
            Step step = readStep(body.substring(split), name);
            if (step == null) break;
            steps.add(step);
            start = previous;
            base = body.substring(1, split - 1);
        }
        Collections.reverse(steps);
        return new FormulaStack(source.substring(0, start), base, source.substring(end), List.copyOf(steps));
    }

    private static boolean identifier(String name) {
        return name.matches("[A-Za-z][A-Za-z0-9_]*") && !List.of("x", "y", "z", "type", "data", "pi", "e")
            .contains(name);
    }

    private static boolean declared(String prefix, String name) {
        return Pattern.compile("(?:^|;)\\s*" + Pattern.quote(name) + "\\s*=(?!=)")
            .matcher(prefix)
            .find();
    }

    private static Step readStep(String right, String name) {
        for (Operation op : Operation.values()) {
            if (!right.startsWith(op.operator)) continue;
            String group = right.substring(op.operator.length());
            boolean paused = group.startsWith(op.pausePrefix() + "(");
            if (paused) group = group.substring(
                op.pausePrefix()
                    .length(),
                group.length() - 1);
            if (group.startsWith("(") && closing(group) == group.length() - 1)
                return new Step(op, group.substring(1, group.length() - 1), !paused, name);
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
        for (int i = 0; i < steps.size(); i++) {
            String name = steps.get(i).name;
            if (!name.isEmpty()) return prefix.length() + name.length() + 1 + i + 1;
        }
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
        StringBuilder statements = new StringBuilder(prefix);
        for (Step step : next) {
            result = step.apply(result);
            if (!step.name.isEmpty()) {
                statements.append(step.name)
                    .append('=')
                    .append(result)
                    .append(';');
                result = step.name;
            }
        }
        return statements + result + suffix;
    }

    String problem(int index, Step step) {
        String test = step.test;
        if (test.trim()
            .isEmpty()) return "Enter a test such as y >= 0";
        if (test.indexOf(';') >= 0 || closing("(" + test + ")") != test.length() + 1)
            return "Use one test with balanced parentheses";
        if (!step.name.isEmpty()) {
            if (!identifier(step.name)) return "Use a new name starting with a letter, such as rim";
            if (declared(prefix, step.name)) return "This name is already assigned";
            for (int i = 0; i < steps.size(); i++) {
                if (i != index && steps.get(i).name.equals(step.name)) return "This result name is already taken";
            }
        }
        return problem(edit(index, step));
    }

    String problem(String source) {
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
