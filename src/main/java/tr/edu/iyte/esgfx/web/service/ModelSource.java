package tr.edu.iyte.esgfx.web.service;

/**
 * Where a request's models come from: a bundled example named by its short
 * name, or the file contents themselves. Requests carry the content rather than
 * a server-side handle so that nothing has to survive between them.
 *
 * <p>{@code featureModelXml} keeps its name from when FeatureIDE XML was the
 * only format; it may equally hold a model in the Universal Variability
 * Language, which the loader translates.
 */
public record ModelSource(String splName, String featureModelXml, String esgFxXml) {

    public boolean isUpload() {
        return splName == null || splName.isBlank();
    }

    /** The label of a model that came with the request, where a built-in model shows its short name. */
    public static final String UPLOADED = "Uploaded";

    public String displayName() {
        return isUpload() ? UPLOADED : splName;
    }
}
