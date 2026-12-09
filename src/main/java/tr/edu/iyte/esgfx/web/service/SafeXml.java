package tr.edu.iyte.esgfx.web.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Document;
import org.xml.sax.SAXException;

/**
 * The one way the web layer parses XML that came with a request.
 *
 * <p>The parser refuses a document type declaration, which is the vehicle of
 * an external entity (XXE) attack, and neither expands entity references nor
 * follows XInclude. Every reader of an uploaded file goes through here, so
 * the configuration cannot drift between them.
 */
final class SafeXml {

    private static final String DISALLOW_DOCTYPE = "http://apache.org/xml/features/disallow-doctype-decl";

    private SafeXml() {
    }

    /**
     * @throws SAXException if the content is not well-formed XML, or declares a document type
     */
    static Document parse(String xml) throws SAXException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(DISALLOW_DOCTYPE, true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            // The default handler prints the error to the server's output as well.
            builder.setErrorHandler(null);
            return builder.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        } catch (ParserConfigurationException | IOException e) {
            // Neither can happen for a string and a parser of the JDK; if one
            // does, the content must not be taken as safe.
            throw new SAXException("The XML parser could not be set up: " + e.getMessage(), e);
        }
    }

    /** The document, or null when the content is not well-formed XML. */
    static Document parseOrNull(String xml) {
        try {
            return parse(xml);
        } catch (SAXException e) {
            return null;
        }
    }
}
