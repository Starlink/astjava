package uk.ac.starlink.ast;

/**
 * An event of a YAML document, as {@link YamlEventReader} gives it. An anchor or alias has its name
 * as written in the document, and a tag has its handle resolved.
 */
// MODERN-JAVA(16): record
final class YamlEvent {

    /** The types of event. */
    enum Kind {
        STREAM_START,
        STREAM_END,
        DOCUMENT_START,
        DOCUMENT_END,
        MAPPING_START,
        MAPPING_END,
        SEQUENCE_START,
        SEQUENCE_END,
        SCALAR,
        ALIAS
    }

    final Kind kind;

    /** The anchor of a mapping, sequence or scalar, or the anchor an alias names; null for none. */
    final String anchor;

    /** The tag of a mapping, sequence or scalar, or null for none. */
    final String tag;

    /** The text of a scalar, or null for any other event. */
    final String value;

    /** Whether the event is a scalar in single or double quotes. */
    final boolean quoted;

    YamlEvent(Kind kind, String anchor, String tag, String value, boolean quoted) {
        this.kind = kind;
        this.anchor = anchor;
        this.tag = tag;
        this.value = value;
        this.quoted = quoted;
    }

    /** The name of the event's type in libyaml, which messages give. */
    // C: yamlchan.c YamlEventType (:21178).
    String cName() {
        return "YAML_" + kind.name() + "_EVENT";
    }
}
