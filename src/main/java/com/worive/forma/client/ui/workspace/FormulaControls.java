package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.worive.forma.common.core.Expression;

/** Leading integer assignments remain ordinary expression source, including in presets. */
final class FormulaControls {

    static final int LIMIT = 3;
    private static final Pattern ASSIGNMENT = Pattern
        .compile("\\s*([A-Za-z][A-Za-z0-9_]{0,11})\\s*=\\s*([0-9]{1,3})\\s*;");
    private String source = "";
    private final List<Parameter> controls = new ArrayList<>();

    record Parameter(String name, int value, int start, int end) {}

    int update(String current) {
        if (source.equals(current)) return controls.size();
        source = current;
        controls.clear();
        Matcher matcher = ASSIGNMENT.matcher(source);
        while (controls.size() < LIMIT && matcher.lookingAt()) {
            String name = matcher.group(1);
            int value = Integer.parseInt(matcher.group(2));
            if (value > 256 || List.of("x", "y", "z", "type", "data")
                .contains(name)
                || controls.stream()
                    .anyMatch(p -> p.name.equals(name)))
                break;
            controls.add(new Parameter(name, value, matcher.start(2), matcher.end(2)));
            matcher.region(matcher.end(), source.length());
        }
        return controls.size();
    }

    Parameter get(int index) {
        return controls.get(index);
    }

    String change(int index, int value) {
        Parameter p = get(index);
        String next = source.substring(0, p.start) + value + source.substring(p.end);
        if (next.length() > Expression.MAX_LENGTH) return source;
        update(next);
        return next;
    }
}
