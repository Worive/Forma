package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import com.worive.forma.client.ui.workspace.FormulaStack.Operation;
import com.worive.forma.client.ui.workspace.FormulaStack.Step;

public class FormulaStackTest {

    @Test
    public void multipleBranchesRoundTripWithParametersAndPausedInputs() {
        String source = "r = 3;type=5;rim=((x<r)&&(y))||(z);cap=(rim)&&!(x);((cap)||(rim))&& (1||(rim||cap)); ";
        FormulaStack stack = FormulaStack.read(source);
        assertEquals("r = 3;type=5;", stack.prefix());
        assertEquals(source.indexOf("x<r"), stack.baseStart());
        assertEquals(
            List.of(
                new Step(Operation.KEEP, "y", true),
                new Step(Operation.UNION, "z", true, "rim"),
                new Step(Operation.CUT, "x", true, "cap"),
                new Step(Operation.UNION, "rim", true),
                new Step(Operation.KEEP, "rim||cap", false)),
            stack.steps());
        assertEquals(
            source,
            stack.edit(
                0,
                stack.steps()
                    .get(0)));
        assertFalse(
            stack.problem(stack.edit(2, null))
                .isEmpty());
        assertFalse(
            stack.problem(1, new Step(Operation.UNION, "z", true, "edge"))
                .isEmpty());
        assertTrue(
            stack.problem(
                1,
                stack.steps()
                    .get(1)
                    .toggle())
                .isEmpty());
        FormulaControls controls = new FormulaControls();
        assertEquals(1, controls.update(source));
        assertEquals(
            stack.steps(),
            FormulaStack.read(controls.change(0, 100))
                .steps());
    }

    @Test
    public void namesCannotShadowInputsOrInjectStatements() {
        FormulaStack stack = FormulaStack.read("r = 2;rim=(x)||(y);rim");
        for (String invalid : List.of("r", "rim", "x", "type", "data", "pi", "e", "1a", "a;b", "a=b", "a b")) {
            assertFalse(
                invalid,
                stack.problem(-1, new Step(Operation.KEEP, "z", true, invalid))
                    .isEmpty());
        }
        assertTrue(
            stack.problem(-1, new Step(Operation.KEEP, "rim", true, "edge_2"))
                .isEmpty());
        for (String source : List.of("x=(x)||(y);x", "data=(x)||(y);data", "r=2;r=(x)||(y);r")) {
            assertTrue(
                FormulaStack.read(source)
                    .steps()
                    .isEmpty());
        }
    }
}
