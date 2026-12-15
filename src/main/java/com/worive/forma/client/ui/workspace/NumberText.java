package com.worive.forma.client.ui.workspace;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.TextEdit;
import com.worive.forma.client.ui.widget.TextField;
import com.worive.forma.common.core.Expression;

/** Whole-number fields that also take arithmetic such as "24+6" or "64/2", evaluated with {@link Expression}. */
final class NumberText {

    private NumberText() {}

    static TextEdit edit(int value, TextEdit.Clipboard clipboard) {
        return new TextEdit(Integer.toString(value), 24, text -> text.matches("[0-9+\\-*/%^(). ]*"), clipboard);
    }

    static TextField field(IntSupplier current, IntConsumer change, int min, int max, Input input,
        TextEdit.Clipboard clipboard) {
        TextField field = field(current, change, min, () -> max, input, clipboard);
        field.help = "Enter " + min + "–" + max + " blocks · arithmetic supported";
        return field;
    }

    static TextField field(IntSupplier current, IntConsumer change, int min, IntSupplier limit, Input input,
        TextEdit.Clipboard clipboard) {
        TextField field = showResult(
            new NumberField(
                edit(current.getAsInt(), clipboard),
                "",
                text -> { if (inRange(text, min, limit.getAsInt())) change.accept(value(text)); },
                () -> {},
                text -> inRange(text, min, limit.getAsInt())));
        field.enter = () -> { if (inRange(field.value(), min, limit.getAsInt())) input.focus(null); };
        field.step = steps -> {
            int next = Math.max(min, Math.min(limit.getAsInt(), current.getAsInt() + steps));
            change.accept(next);
            field.set(Integer.toString(next));
        };
        return field;
    }

    /** The rounded value, or null when the text is not a number or arithmetic of numbers. */
    static Integer value(String text) {
        return Expression.integer(text);
    }

    static boolean inRange(String text, int min, int max) {
        Integer value = value(text);
        return value != null && value >= min && value <= max;
    }

    /** Shows what typed arithmetic evaluates to, such as "= 30", inside the field. */
    static TextField showResult(TextField field) {
        field.result = text -> {
            if (text.trim()
                .matches("-?[0-9]*")) return "";
            Integer value = value(text);
            return value == null ? "" : "= " + value;
        };
        return field;
    }
}
