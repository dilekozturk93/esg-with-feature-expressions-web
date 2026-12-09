package tr.edu.iyte.esgfx.web.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;


import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import de.vill.exception.ParseError;
import de.vill.exception.ParseErrorList;
import de.vill.main.UVLModelFactory;
import de.vill.model.Attribute;
import de.vill.model.Feature;
import de.vill.model.FeatureModel;
import de.vill.model.FeatureType;
import de.vill.model.Group;
import de.vill.model.constraint.AndConstraint;
import de.vill.model.constraint.Constraint;
import de.vill.model.constraint.EquivalenceConstraint;
import de.vill.model.constraint.ImplicationConstraint;
import de.vill.model.constraint.LiteralConstraint;
import de.vill.model.constraint.NotConstraint;
import de.vill.model.constraint.OrConstraint;
import de.vill.model.constraint.ParenthesisConstraint;

/**
 * Translates a feature model between the Universal Variability Language and
 * the FeatureIDE XML the rest of the tool works on.
 *
 * <p>UVL comes in at the door and is turned into FeatureIDE XML there, so
 * nothing behind it has to know two formats. What is supported is UVL's
 * Boolean level: the feature tree with mandatory, optional, or and alternative
 * groups, the {@code abstract} attribute, and constraints built from
 * {@code !}, {@code &}, {@code |}, {@code =>} and {@code <=>}. That is exactly
 * what a FeatureIDE model can say. A model that needs more (typed features,
 * feature cardinalities, arithmetic, imports) is refused with a message that
 * names the construct, rather than read as something it does not mean.
 *
 * <p>Two things UVL allows have no direct counterpart in FeatureIDE XML and
 * are rewritten without changing the products:
 * <ul>
 * <li>a feature with several groups, of which one is an or or an alternative
 * group: the members of that group become optional children, and the group's
 * rule (at least one of them, or exactly one) is written as constraints, so
 * no feature is added;
 * <li>a group cardinality that amounts to one of the four group kinds
 * ({@code [1..*]} is or, {@code [1..1]} alternative, {@code [0..*]} optional,
 * all-of-n mandatory): it is read as that kind.
 * </ul>
 */
@Service
public class UvlConverter {

    private static final Pattern PLAIN_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    /** Words UVL reads as part of its own syntax; a feature of that name has to be quoted. */
    private static final Set<String> UVL_KEYWORDS = Set.of("include", "namespace", "imports", "as", "features",
            "cardinality", "constraint", "constraints", "sum", "avg", "len", "floor", "ceil", "String", "Integer",
            "Real", "Arithmetic", "Type", "or", "alternative", "optional", "mandatory", "Boolean", "true", "false");

    /** Some editors put this character at the start of a file. */
    private static final char BYTE_ORDER_MARK = '\uFEFF';

    /**
     * An alternative group that shares its parent with another group is written
     * as one constraint for every two of its members, so the number of
     * constraints grows with the square of the group. Beyond this many members
     * the model is refused.
     */
    static final int MAX_REWRITTEN_ALTERNATIVES = 200;

    /** FeatureIDE XML starts with a tag; anything else handed in as a feature model is taken to be UVL. */
    public static boolean looksLikeUvl(String content) {
        if (content == null) {
            return false;
        }
        for (int i = 0; i < content.length(); i++) {
            char c = content.charAt(i);
            if (c == BYTE_ORDER_MARK || Character.isWhitespace(c)) {
                continue;
            }
            return c != '<';
        }
        return false;
    }

    // ------------------------------------------------------------ UVL -> XML

    /**
     * A UVL model as FeatureIDE XML, with what was left out or rewritten on
     * the way. The products are those of the UVL model in every case; the
     * notes are there so that nothing about the file changes unannounced.
     */
    public record Translation(String featureIdeXml, List<String> notes) {
    }

    public Translation translate(String uvl) {
        FeatureModel model;
        try {
            // The parser would fetch an imported model from the file system by
            // name. An upload has no business reading the server's files, and
            // a single file is all there is, so an import is refused instead.
            model = new UVLModelFactory().parse(uvl, name -> {
                throw new InvalidModelException("The UVL model imports \"" + name
                        + "\". Imports are not supported: give the model as a single file.");
            });
        } catch (InvalidModelException e) {
            throw e;
        } catch (ParseErrorList errors) {
            // The parser reports every error it found; the first few say enough.
            List<String> messages = new ArrayList<>();
            for (ParseError error : errors.getErrorList()) {
                if (messages.size() == 3) {
                    messages.add("and " + (errors.getErrorList().size() - 3) + " more");
                    break;
                }
                messages.add(describe(error));
            }
            throw new InvalidModelException("The UVL file could not be read: " + String.join("; ", messages));
        } catch (ParseError e) {
            throw new InvalidModelException("The UVL file could not be read: " + describe(e));
        } catch (RuntimeException e) {
            throw new InvalidModelException("The UVL file could not be read: "
                    + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }

        Feature root = model.getRootFeature();
        if (root == null) {
            throw new InvalidModelException("The UVL file declares no features.");
        }
        if (!model.getImports().isEmpty()) {
            throw new InvalidModelException(
                    "The UVL model has imports. Imports are not supported: give the model as a single file.");
        }

        Set<String> names = new HashSet<>();
        collectNames(root, names);

        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?>\n<featureModel>\n\t<struct>\n");
        List<String> groupRules = new ArrayList<>();
        Notes notes = new Notes();
        writeFeature(xml, root, " mandatory=\"true\"", groupRules, notes, 2);
        xml.append("\t</struct>\n\t<constraints>\n");
        for (String rule : groupRules) {
            xml.append("\t\t<rule>").append(rule).append("</rule>\n");
        }
        for (Constraint constraint : model.getOwnConstraints()) {
            xml.append("\t\t<rule>\n");
            writeConstraint(xml, constraint, 3);
            xml.append("\t\t</rule>\n");
        }
        xml.append("\t</constraints>\n</featureModel>\n");
        return new Translation(xml.toString(), notes.asSentences());
    }

    /** What the translation did that a reader of the UVL file would not expect to find undone. */
    private static final class Notes {

        private final List<String> ignoredAttributes = new ArrayList<>();
        private final List<String> groupsAsConstraints = new ArrayList<>();
        private final List<String> cardinalities = new ArrayList<>();

        List<String> asSentences() {
            List<String> sentences = new ArrayList<>();
            if (!groupsAsConstraints.isEmpty()) {
                sentences.add("A feature here has one kind of group. The or and alternative groups under "
                        + listed(groupsAsConstraints) + ", which " + (groupsAsConstraints.size() == 1 ? "has" : "have")
                        + " several groups, were read as optional features with constraints. The products are the same.");
            }
            if (!cardinalities.isEmpty()) {
                sentences.add("Group cardinalities were read as the group kind they amount to: "
                        + listed(cardinalities) + ".");
            }
            if (!ignoredAttributes.isEmpty()) {
                sentences.add("Attributes other than abstract are not used and were left out: "
                        + listed(ignoredAttributes) + ". They will not be in a model downloaded from here.");
            }
            if (!sentences.isEmpty()) {
                sentences.add("Comments and the namespace of the UVL file are not kept either; keep the original file.");
            }
            return sentences;
        }

        private static String listed(List<String> items) {
            int shown = Math.min(items.size(), 5);
            String text = String.join(", ", items.subList(0, shown));
            return items.size() > shown ? text + " and " + (items.size() - shown) + " more" : text;
        }
    }

    private static String describe(ParseError error) {
        String message = error.getMessage() == null ? "syntax error" : error.getMessage();
        return error.getLine() > 0 ? "line " + error.getLine() + ": " + message : message;
    }

    private static void collectNames(Feature feature, Set<String> names) {
        if (!names.add(feature.getFeatureName())) {
            throw new InvalidModelException("The feature \"" + feature.getFeatureName()
                    + "\" occurs more than once in the UVL model.");
        }
        for (Group group : feature.getChildren()) {
            for (Feature child : group.getFeatures()) {
                collectNames(child, names);
            }
        }
    }

    /** A child together with how it hangs under an and-parent. */
    private record Child(Feature feature, boolean mandatory) {
    }

    /** An or or alternative group. */
    private record Choice(String tag, List<Feature> features) {
    }

    private void writeFeature(StringBuilder xml, Feature feature, String mandatoryAttribute,
            List<String> groupRules, Notes notes, int depth) {
        requireBoolean(feature);
        for (String attribute : feature.getAttributes().keySet()) {
            if (!attribute.equals("abstract")) {
                notes.ignoredAttributes.add(attribute + " of " + feature.getFeatureName());
            }
        }

        List<Child> plain = new ArrayList<>();
        List<Choice> choices = new ArrayList<>();
        for (Group group : feature.getChildren()) {
            List<Feature> members = group.getFeatures();
            if (members.isEmpty()) {
                continue;
            }
            String kind = kindOf(group, feature);
            if (group.GROUPTYPE == Group.GroupType.GROUP_CARDINALITY) {
                notes.cardinalities.add("[" + group.getLowerBound() + ".."
                        + (group.getUpperBound() == null ? group.getLowerBound() : group.getUpperBound())
                        + "] under " + feature.getFeatureName() + " as " + kind);
            }
            switch (kind) {
            case "mandatory" -> members.forEach(member -> plain.add(new Child(member, true)));
            case "optional" -> members.forEach(member -> plain.add(new Child(member, false)));
            case "or" -> choices.add(new Choice("or", members));
            default -> choices.add(new Choice("alt", members));
            }
        }

        String attributes = (isAbstract(feature) ? " abstract=\"true\"" : "") + mandatoryAttribute
                + " name=\"" + escape(feature.getFeatureName()) + "\"";
        String indent = "\t".repeat(depth);

        if (plain.isEmpty() && choices.isEmpty()) {
            xml.append(indent).append("<feature").append(attributes).append("/>\n");
            return;
        }

        // A single or or alternative group and nothing else is what a
        // FeatureIDE or/alt feature is.
        if (plain.isEmpty() && choices.size() == 1) {
            Choice only = choices.get(0);
            xml.append(indent).append('<').append(only.tag()).append(attributes).append(">\n");
            for (Feature member : only.features()) {
                writeFeature(xml, member, "", groupRules, notes, depth + 1);
            }
            xml.append(indent).append("</").append(only.tag()).append(">\n");
            return;
        }

        // Several groups under one feature, which a FeatureIDE feature cannot
        // hold. The feature becomes an and feature; the members of each or and
        // alternative group become its optional children, and what the group
        // demands of them is said by constraints instead.
        if (!choices.isEmpty()) {
            notes.groupsAsConstraints.add(feature.getFeatureName());
        }
        xml.append(indent).append("<and").append(attributes).append(">\n");
        for (Child child : plain) {
            writeFeature(xml, child.feature(), child.mandatory() ? " mandatory=\"true\"" : "", groupRules, notes, depth + 1);
        }
        for (Choice choice : choices) {
            // A group of one leaves no choice: its member is simply mandatory.
            boolean single = choice.features().size() == 1;
            for (Feature member : choice.features()) {
                writeFeature(xml, member, single ? " mandatory=\"true\"" : "", groupRules, notes, depth + 1);
            }
            if (!single) {
                groupRules.add(atLeastOne(feature, choice.features()));
                if (choice.tag().equals("alt")) {
                    if (choice.features().size() > MAX_REWRITTEN_ALTERNATIVES) {
                        throw new InvalidModelException("The alternative group under \"" + feature.getFeatureName()
                                + "\" has " + choice.features().size() + " features and shares its parent with "
                                + "another group. Such a group can be read with at most "
                                + MAX_REWRITTEN_ALTERNATIVES + " features.");
                    }
                    for (int a = 0; a < choice.features().size(); a++) {
                        for (int b = a + 1; b < choice.features().size(); b++) {
                            groupRules.add(notBoth(choice.features().get(a), choice.features().get(b)));
                        }
                    }
                }
            }
        }
        xml.append(indent).append("</and>\n");
    }

    /** parent => (first | (second | ...)) */
    private static String atLeastOne(Feature parent, List<Feature> members) {
        String disjunction = var(members.get(members.size() - 1));
        for (int i = members.size() - 2; i >= 0; i--) {
            disjunction = "<disj>" + var(members.get(i)) + disjunction + "</disj>";
        }
        return "<imp>" + var(parent) + disjunction + "</imp>";
    }

    /** one => !other */
    private static String notBoth(Feature one, Feature other) {
        return "<imp>" + var(one) + "<not>" + var(other) + "</not></imp>";
    }

    private static String var(Feature feature) {
        return "<var>" + escape(feature.getFeatureName()) + "</var>";
    }

    private static String kindOf(Group group, Feature parent) {
        switch (group.GROUPTYPE) {
        case MANDATORY:
            return "mandatory";
        case OPTIONAL:
            return "optional";
        case OR:
            return "or";
        case ALTERNATIVE:
            return "alternative";
        default:
            break;
        }
        int size = group.getFeatures().size();
        String lower = group.getLowerBound();
        String upper = group.getUpperBound() == null ? lower : group.getUpperBound();
        try {
            int low = Integer.parseInt(lower.trim());
            int high = "*".equals(upper.trim()) ? size : Math.min(size, Integer.parseInt(upper.trim()));
            if (low == 0 && high == size) {
                return "optional";
            }
            if (low == size) {
                return "mandatory";
            }
            if (low == 1 && high == size) {
                return "or";
            }
            if (low == 1 && high == 1) {
                return "alternative";
            }
        } catch (NumberFormatException | NullPointerException e) {
            // Falls through to the refusal below.
        }
        throw new InvalidModelException("The group cardinality [" + lower + ".." + upper + "] under \""
                + parent.getFeatureName() + "\" (" + size + " features) is not supported. Only cardinalities "
                + "that amount to a mandatory, optional, or, or alternative group can be read.");
    }

    private static void requireBoolean(Feature feature) {
        FeatureType type = feature.getFeatureType();
        if (type != null && type != FeatureType.BOOL) {
            throw new InvalidModelException("The feature \"" + feature.getFeatureName() + "\" has the type "
                    + type + ". Only Boolean features are supported.");
        }
        if (feature.getLowerBound() != null || feature.getUpperBound() != null) {
            throw new InvalidModelException("The feature \"" + feature.getFeatureName()
                    + "\" has a feature cardinality, which is not supported.");
        }
    }

    private static boolean isAbstract(Feature feature) {
        Attribute<?> attribute = feature.getAttributes().get("abstract");
        return attribute != null && !Boolean.FALSE.equals(attribute.getValue())
                && !"false".equalsIgnoreCase(String.valueOf(attribute.getValue()));
    }

    private void writeConstraint(StringBuilder xml, Constraint constraint, int depth) {
        String indent = "\t".repeat(depth);
        if (constraint instanceof ParenthesisConstraint parenthesis) {
            writeConstraint(xml, parenthesis.getContent(), depth);
        } else if (constraint instanceof LiteralConstraint literal) {
            String name = literal.getFeature() != null ? literal.getFeature().getFeatureName() : literal.getLiteral();
            xml.append(indent).append("<var>").append(escape(name)).append("</var>\n");
        } else if (constraint instanceof NotConstraint not) {
            xml.append(indent).append("<not>\n");
            writeConstraint(xml, not.getContent(), depth + 1);
            xml.append(indent).append("</not>\n");
        } else if (constraint instanceof AndConstraint and) {
            writeBinary(xml, "conj", and.getLeft(), and.getRight(), depth);
        } else if (constraint instanceof OrConstraint or) {
            writeBinary(xml, "disj", or.getLeft(), or.getRight(), depth);
        } else if (constraint instanceof ImplicationConstraint implication) {
            writeBinary(xml, "imp", implication.getLeft(), implication.getRight(), depth);
        } else if (constraint instanceof EquivalenceConstraint equivalence) {
            writeBinary(xml, "eq", equivalence.getLeft(), equivalence.getRight(), depth);
        } else {
            throw new InvalidModelException("The constraint \"" + constraint + "\" is not a Boolean constraint. "
                    + "Only constraints built from !, &, |, => and <=> over features are supported.");
        }
    }

    private void writeBinary(StringBuilder xml, String tag, Constraint left, Constraint right, int depth) {
        String indent = "\t".repeat(depth);
        xml.append(indent).append('<').append(tag).append(">\n");
        writeConstraint(xml, left, depth + 1);
        writeConstraint(xml, right, depth + 1);
        xml.append(indent).append("</").append(tag).append(">\n");
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    // ------------------------------------------------------------ XML -> UVL

    public String toUvl(String featureIdeXml) {
        Document document;
        try {
            document = SafeXml.parse(featureIdeXml);
        } catch (SAXException e) {
            throw new InvalidModelException("The feature model could not be read as FeatureIDE XML: "
                    + e.getMessage());
        }

        Element struct = firstElement(document.getDocumentElement(), "struct");
        Element root = struct == null ? null : firstFeatureElement(struct);
        if (root == null) {
            throw new InvalidModelException("The feature model has no root feature.");
        }

        StringBuilder uvl = new StringBuilder("features\n");
        writeUvlFeature(uvl, root, 1);

        Element constraints = firstElement(document.getDocumentElement(), "constraints");
        List<String> rules = new ArrayList<>();
        if (constraints != null) {
            NodeList children = constraints.getChildNodes();
            for (int i = 0; i < children.getLength(); i++) {
                if (children.item(i) instanceof Element rule && rule.getTagName().equals("rule")) {
                    Element expression = firstExpression(rule);
                    if (expression != null) {
                        rules.add(uvlConstraint(expression, true));
                    }
                }
            }
        }
        if (!rules.isEmpty()) {
            uvl.append("\nconstraints\n");
            for (String rule : rules) {
                uvl.append('\t').append(rule).append('\n');
            }
        }
        return uvl.toString();
    }

    private void writeUvlFeature(StringBuilder uvl, Element feature, int depth) {
        String indent = "\t".repeat(depth);
        uvl.append(indent).append(uvlName(feature.getAttribute("name")));
        if (Boolean.parseBoolean(feature.getAttribute("abstract"))) {
            uvl.append(" {abstract}");
        }
        uvl.append('\n');

        List<Element> children = featureElements(feature);
        if (children.isEmpty()) {
            return;
        }
        String groupIndent = "\t".repeat(depth + 1);
        String tag = feature.getTagName();
        if (tag.equals("or") || tag.equals("alt")) {
            uvl.append(groupIndent).append(tag.equals("or") ? "or" : "alternative").append('\n');
            for (Element child : children) {
                writeUvlFeature(uvl, child, depth + 2);
            }
            return;
        }
        for (boolean mandatory : new boolean[] { true, false }) {
            boolean headed = false;
            for (Element child : children) {
                if (Boolean.parseBoolean(child.getAttribute("mandatory")) != mandatory) {
                    continue;
                }
                if (!headed) {
                    uvl.append(groupIndent).append(mandatory ? "mandatory" : "optional").append('\n');
                    headed = true;
                }
                writeUvlFeature(uvl, child, depth + 2);
            }
        }
    }

    private String uvlConstraint(Element expression, boolean top) {
        List<Element> operands = elementChildren(expression);
        String text;
        switch (expression.getTagName()) {
        case "var":
            return uvlName(expression.getTextContent().trim());
        case "not":
            requireOperands(expression, operands, 1, 1);
            return "!" + uvlConstraint(operands.get(0), false);
        case "conj":
            requireOperands(expression, operands, 1, Integer.MAX_VALUE);
            text = join(operands, " & ");
            break;
        case "disj":
            requireOperands(expression, operands, 1, Integer.MAX_VALUE);
            text = join(operands, " | ");
            break;
        case "imp":
            requireOperands(expression, operands, 2, 2);
            text = join(operands, " => ");
            break;
        case "eq":
            requireOperands(expression, operands, 2, 2);
            text = join(operands, " <=> ");
            break;
        default:
            throw new InvalidModelException("The constraint element <" + expression.getTagName()
                    + "> cannot be written as UVL.");
        }
        return top ? text : "(" + text + ")";
    }

    private static void requireOperands(Element expression, List<Element> operands, int least, int most) {
        if (operands.size() < least || operands.size() > most) {
            String wanted = least == most ? String.valueOf(least) : "at least " + least;
            throw new InvalidModelException("The constraint element <" + expression.getTagName() + "> has "
                    + operands.size() + " operands where " + wanted + " " + (least == 1 && most == 1 ? "is" : "are")
                    + " expected, so the constraint cannot be written as UVL.");
        }
    }

    private String join(List<Element> operands, String operator) {
        List<String> parts = new ArrayList<>();
        for (Element operand : operands) {
            parts.add(uvlConstraint(operand, false));
        }
        return String.join(operator, parts);
    }

    /** A name is written bare when UVL can read it bare, and in double quotes otherwise. */
    private static String uvlName(String name) {
        if (PLAIN_NAME.matcher(name).matches() && !UVL_KEYWORDS.contains(name)) {
            return name;
        }
        // UVL keeps the dot for references into an imported model, quoted or not.
        if (name.contains(".") || name.contains("\"") || name.contains("\n")) {
            throw new InvalidModelException("The feature name \"" + name.replace("\"", "'")
                    + "\" cannot be written in UVL, which does not allow a dot, a double quote or a line "
                    + "break in a name. Rename the feature to download the model as UVL.");
        }
        return "\"" + name + "\"";
    }

    private static Element firstElement(Element parent, String tag) {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof Element element && element.getTagName().equals(tag)) {
                return element;
            }
        }
        return null;
    }

    private static Element firstFeatureElement(Element parent) {
        List<Element> features = featureElements(parent);
        return features.isEmpty() ? null : features.get(0);
    }

    private static Element firstExpression(Element rule) {
        List<Element> elements = elementChildren(rule);
        return elements.isEmpty() ? null : elements.get(0);
    }

    private static List<Element> featureElements(Node parent) {
        List<Element> result = new ArrayList<>();
        for (Element child : elementChildren(parent)) {
            String tag = child.getTagName();
            if (tag.equals("and") || tag.equals("or") || tag.equals("alt") || tag.equals("feature")) {
                result.add(child);
            }
        }
        return result;
    }

    private static List<Element> elementChildren(Node parent) {
        List<Element> result = new ArrayList<>();
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof Element element && !element.getTagName().equals("graphics")
                    && !element.getTagName().equals("description")) {
                result.add(element);
            }
        }
        return result;
    }
}
