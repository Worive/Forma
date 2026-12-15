package com.worive.forma.common.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A WorldEdit-style expression over x, y, and z. Statements are separated by semicolons, and the last one gives the
 * result. Assignments update x, y, and z or declare local variables. Values above zero count as true. Generation also
 * reads and assigns type and data, a legacy block ID and metadata.
 */
public final class Expression {

    public static final int MAX_LENGTH = 256;

    /** Maps block positions to expression coordinates and back, like WorldEdit's zero and unit vectors. */
    public enum Coordinates {

        NORMALIZED("Normalized"),
        WORLD("World"),
        CENTER("Center");

        public final String label;

        Coordinates(String label) {
            this.label = label;
        }
    }

    public static final class SyntaxError extends IllegalArgumentException {

        public final int column;

        SyntaxError(String problem, int index) {
            super(problem + " at column " + (index + 1));
            column = index + 1;
        }
    }

    @FunctionalInterface
    private interface Node {

        double eval(double[] variables);
    }

    private final List<Node> statements;
    private final int variables;
    private final boolean assignsBlock;

    private Expression(List<Node> statements, int variables, boolean assignsBlock) {
        this.statements = statements;
        this.variables = variables;
        this.assignsBlock = assignsBlock;
    }

    public static Expression compile(String source) {
        return new Parser(source).parse();
    }

    /**
     * A typed number such as "24+6", "64/2", or "-3*4", rounded to the nearest whole number. Null when the text is not
     * an expression of constants or the result does not fit an int.
     */
    public static Integer integer(String text) {
        if (text.trim()
            .isEmpty()) return null;
        try {
            Parser parser = new Parser(text);
            parser.names.clear();
            Expression expression = parser.parse();
            double[] values = new double[expression.variables];
            double result = 0;
            for (Node statement : expression.statements) result = statement.eval(values);
            if (Double.isNaN(result) || result < Integer.MIN_VALUE || result > Integer.MAX_VALUE) return null;
            return (int) Math.round(result);
        } catch (SyntaxError error) {
            return null;
        }
    }

    /**
     * Evaluates with x, y, z, and optionally type and data from the array and writes their assigned values back.
     * Returns the last value.
     */
    public double evaluate(double[] xyz) {
        double[] values = Arrays.copyOf(xyz, variables);
        double result = 0;
        for (Node statement : statements) result = statement.eval(values);
        System.arraycopy(values, 0, xyz, 0, xyz.length);
        return result;
    }

    /** Whether the expression assigns type or data, so generation places that legacy block instead of the output. */
    public boolean assignsBlock() {
        return assignsBlock;
    }

    /**
     * The legacy block ID and metadata a generated cell gets, like WorldEdit's {@code //generate}: type and data start
     * as the output block's and keep what the expression assigns. Values are truncated to whole numbers.
     */
    public int[] block(Frame frame, BlockPos pos, int type, int data) {
        double[] local = frame.local(pos.x, pos.y, pos.z);
        double[] values = { local[0], local[1], local[2], type, data };
        evaluate(values);
        return new int[] { (int) values[3], (int) values[4] };
    }

    /**
     * Whether a biome formula sets column x, z. Like WorldEdit's {@code //generatebiome}, y is the middle height of the
     * frame's bounds.
     */
    public boolean coversColumn(Frame frame, int x, int z) {
        return evaluate(frame.local(x, frame.middleY, z)) > 0;
    }

    /** Whether generation places a block here. Hollow keeps only cells with a neighbor outside the shape. */
    public boolean generates(Frame frame, BlockPos pos, boolean hollow) {
        if (!inside(frame, pos.x, pos.y, pos.z)) return false;
        if (!hollow) return true;
        return !inside(frame, pos.x - 1, pos.y, pos.z) || !inside(frame, pos.x + 1, pos.y, pos.z)
            || !inside(frame, pos.x, pos.y - 1, pos.z)
            || !inside(frame, pos.x, pos.y + 1, pos.z)
            || !inside(frame, pos.x, pos.y, pos.z - 1)
            || !inside(frame, pos.x, pos.y, pos.z + 1);
    }

    private boolean inside(Frame frame, int x, int y, int z) {
        return evaluate(frame.local(x, y, z)) > 0;
    }

    /** The source position deformation samples for this cell, or null when the result is not a number. */
    public BlockPos deform(Frame frame, BlockPos pos) {
        double[] xyz = frame.local(pos.x, pos.y, pos.z);
        evaluate(xyz);
        return frame.world(xyz);
    }

    /** The zero and unit vectors of a coordinate mode over a selection's bounds. */
    public static final class Frame {

        private final double[] zero = new double[3];
        private final double[] unit = { 1, 1, 1 };
        private final double middleY;

        public Frame(Coordinates mode, Cuboid bounds) {
            middleY = (bounds.min.y + bounds.max.y) / 2.0;
            if (mode == Coordinates.WORLD) return;
            int[] min = { bounds.min.x, bounds.min.y, bounds.min.z };
            int[] max = { bounds.max.x, bounds.max.y, bounds.max.z };
            for (int axis = 0; axis < 3; axis++) {
                zero[axis] = (min[axis] + max[axis]) / 2.0;
                if (mode == Coordinates.NORMALIZED && max[axis] > min[axis]) unit[axis] = max[axis] - zero[axis];
            }
        }

        double[] local(double x, double y, double z) {
            return new double[] { (x - zero[0]) / unit[0], (y - zero[1]) / unit[1], (z - zero[2]) / unit[2] };
        }

        BlockPos world(double[] xyz) {
            int[] block = new int[3];
            for (int axis = 0; axis < 3; axis++) {
                double value = Math.floor(xyz[axis] * unit[axis] + zero[axis] + 0.5);
                if (Double.isNaN(value)) return null;
                // Saturate far positions so they stay outside the world instead of wrapping.
                block[axis] = (int) Math.max(-1e9, Math.min(1e9, value));
            }
            return new BlockPos(block[0], block[1], block[2]);
        }
    }

    private static final class Parser {

        private final String source;
        private final List<String> names = new ArrayList<>(Arrays.asList("x", "y", "z", "type", "data"));
        private int pos;
        private boolean assignsBlock;

        Parser(String source) {
            this.source = source;
        }

        Expression parse() {
            if (source.length() > MAX_LENGTH) throw new SyntaxError("Use at most " + MAX_LENGTH + " characters", 0);
            List<Node> statements = new ArrayList<>();
            do {
                if (peek() == 0 && !statements.isEmpty()) break;
                statements.add(statement());
            } while (eat(";"));
            if (peek() != 0) throw new SyntaxError("Unexpected " + (char) peek(), pos);
            return new Expression(statements, names.size(), assignsBlock);
        }

        private Node statement() {
            int start = skip();
            String name = identifier();
            if (name != null) {
                for (String op : new String[] { "=", "+=", "-=", "*=", "/=" }) {
                    if (!source.startsWith(op, skip()) || source.startsWith("==", pos)) continue;
                    if (constant(name) != null) throw new SyntaxError("Cannot assign to " + name, start);
                    int existing = names.indexOf(name);
                    if (existing < 0 && !op.equals("=")) throw new SyntaxError("Unknown variable " + name, start);
                    pos += op.length();
                    Node value = or();
                    int slot = existing >= 0 ? existing : names.size();
                    if (slot == 3 || slot == 4) assignsBlock = true;
                    if (existing < 0) names.add(name);
                    return switch (op) {
                        case "=" -> v -> v[slot] = value.eval(v);
                        case "+=" -> v -> v[slot] += value.eval(v);
                        case "-=" -> v -> v[slot] -= value.eval(v);
                        case "*=" -> v -> v[slot] *= value.eval(v);
                        default -> v -> v[slot] /= value.eval(v);
                    };
                }
                pos = start;
            }
            return or();
        }

        private Node or() {
            Node left = and();
            while (eat("||")) {
                Node a = left, b = and();
                left = v -> a.eval(v) > 0 || b.eval(v) > 0 ? 1 : 0;
            }
            return left;
        }

        private Node and() {
            Node left = comparison();
            while (eat("&&")) {
                Node a = left, b = comparison();
                left = v -> a.eval(v) > 0 && b.eval(v) > 0 ? 1 : 0;
            }
            return left;
        }

        private Node comparison() {
            Node left = additive();
            while (true) {
                Node a = left;
                if (eat("<=")) {
                    Node b = additive();
                    left = v -> a.eval(v) <= b.eval(v) ? 1 : 0;
                } else if (eat(">=")) {
                    Node b = additive();
                    left = v -> a.eval(v) >= b.eval(v) ? 1 : 0;
                } else if (eat("==")) {
                    Node b = additive();
                    left = v -> a.eval(v) == b.eval(v) ? 1 : 0;
                } else if (eat("!=")) {
                    Node b = additive();
                    left = v -> a.eval(v) != b.eval(v) ? 1 : 0;
                } else if (eat("<")) {
                    Node b = additive();
                    left = v -> a.eval(v) < b.eval(v) ? 1 : 0;
                } else if (eat(">")) {
                    Node b = additive();
                    left = v -> a.eval(v) > b.eval(v) ? 1 : 0;
                } else {
                    return left;
                }
            }
        }

        private Node additive() {
            Node left = term();
            while (true) {
                Node a = left;
                if (eat("+")) {
                    Node b = term();
                    left = v -> a.eval(v) + b.eval(v);
                } else if (eat("-")) {
                    Node b = term();
                    left = v -> a.eval(v) - b.eval(v);
                } else {
                    return left;
                }
            }
        }

        private Node term() {
            Node left = unary();
            while (true) {
                Node a = left;
                if (eat("*")) {
                    Node b = unary();
                    left = v -> a.eval(v) * b.eval(v);
                } else if (eat("/")) {
                    Node b = unary();
                    left = v -> a.eval(v) / b.eval(v);
                } else if (eat("%")) {
                    Node b = unary();
                    left = v -> a.eval(v) % b.eval(v);
                } else {
                    return left;
                }
            }
        }

        private Node unary() {
            if (eat("-")) {
                Node a = unary();
                return v -> -a.eval(v);
            }
            if (eat("+")) return unary();
            if (eat("!")) {
                Node a = unary();
                return v -> a.eval(v) > 0 ? 0 : 1;
            }
            return power();
        }

        /** Binds tighter than unary minus and associates to the right, so -2^2 is -4 and 2^3^2 is 512. */
        private Node power() {
            Node base = primary();
            if (!eat("^")) return base;
            Node exponent = unary();
            return v -> Math.pow(base.eval(v), exponent.eval(v));
        }

        private Node primary() {
            int start = skip();
            if (eat("(")) {
                Node inner = or();
                expect(")");
                return inner;
            }
            char c = peek();
            if (c >= '0' && c <= '9' || c == '.') {
                while (pos < source.length() && (Character.isDigit(source.charAt(pos)) || source.charAt(pos) == '.'))
                    pos++;
                try {
                    double value = Double.parseDouble(source.substring(start, pos));
                    return v -> value;
                } catch (NumberFormatException e) {
                    throw new SyntaxError("Invalid number", start);
                }
            }
            String name = identifier();
            if (name == null) throw new SyntaxError(c == 0 ? "Expected a value" : "Unexpected " + c, start);
            if (eat("(")) return call(name, start);
            Double constant = constant(name);
            if (constant != null) return v -> constant;
            int slot = names.indexOf(name);
            if (slot < 0) throw new SyntaxError("Unknown variable " + name, start);
            return v -> v[slot];
        }

        private Node call(String name, int start) {
            int arity = arity(name);
            if (arity == 0) throw new SyntaxError("Unknown function " + name, start);
            List<Node> args = new ArrayList<>();
            do args.add(or()); while (eat(","));
            expect(")");
            if (arity > 0 ? args.size() != arity : args.size() < -arity) {
                String count = arity > 0 ? Integer.toString(arity) : "at least " + -arity;
                throw new SyntaxError(name + " takes " + count + (arity == 1 ? " argument" : " arguments"), start);
            }
            Node[] nodes = args.toArray(new Node[0]);
            return v -> {
                double[] a = new double[nodes.length];
                for (int i = 0; i < a.length; i++) a[i] = nodes[i].eval(v);
                return apply(name, a);
            };
        }

        /** Argument count, negative for a minimum, or zero for an unknown function. */
        private static int arity(String name) {
            return switch (name) {
                case "sin", "cos", "tan", "asin", "acos", "atan", "sinh", "cosh", "tanh", "sqrt", "cbrt", "abs", "floor", "ceil", "round", "exp", "log", "log10" -> 1;
                case "atan2", "pow" -> 2;
                case "min", "max" -> -2;
                default -> 0;
            };
        }

        private static double apply(String name, double[] a) {
            return switch (name) {
                case "sin" -> Math.sin(a[0]);
                case "cos" -> Math.cos(a[0]);
                case "tan" -> Math.tan(a[0]);
                case "asin" -> Math.asin(a[0]);
                case "acos" -> Math.acos(a[0]);
                case "atan" -> Math.atan(a[0]);
                case "sinh" -> Math.sinh(a[0]);
                case "cosh" -> Math.cosh(a[0]);
                case "tanh" -> Math.tanh(a[0]);
                case "sqrt" -> Math.sqrt(a[0]);
                case "cbrt" -> Math.cbrt(a[0]);
                case "abs" -> Math.abs(a[0]);
                case "floor" -> Math.floor(a[0]);
                case "ceil" -> Math.ceil(a[0]);
                case "round" -> Math.round(a[0]);
                case "exp" -> Math.exp(a[0]);
                case "log" -> Math.log(a[0]);
                case "log10" -> Math.log10(a[0]);
                case "atan2" -> Math.atan2(a[0], a[1]);
                case "pow" -> Math.pow(a[0], a[1]);
                case "min" -> Arrays.stream(a)
                    .min()
                    .getAsDouble();
                default -> Arrays.stream(a)
                    .max()
                    .getAsDouble();
            };
        }

        private static Double constant(String name) {
            return switch (name) {
                case "pi" -> Math.PI;
                case "e" -> Math.E;
                default -> null;
            };
        }

        private String identifier() {
            int start = skip();
            if (!Character.isLetter(peek())) return null;
            while (pos < source.length()
                && (Character.isLetterOrDigit(source.charAt(pos)) || source.charAt(pos) == '_')) pos++;
            return source.substring(start, pos);
        }

        private void expect(String token) {
            if (!eat(token)) throw new SyntaxError("Expected " + token, pos);
        }

        private boolean eat(String token) {
            if (!source.startsWith(token, skip())) return false;
            pos += token.length();
            return true;
        }

        private char peek() {
            skip();
            return pos < source.length() ? source.charAt(pos) : 0;
        }

        private int skip() {
            while (pos < source.length() && Character.isWhitespace(source.charAt(pos))) pos++;
            return pos;
        }
    }
}
