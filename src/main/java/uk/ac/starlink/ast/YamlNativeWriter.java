package uk.ac.starlink.ast;

import java.io.IOException;

/**
 * Writes an Object in the NATIVE encoding of a {@link YamlChan}: the description a Native dump
 * holds, as YAML.
 *
 * <p>The document holds one mapping, with no tag, whose one entry is the Object under its class
 * name. An Object is a mapping tagged with its class ({@code !ZoomMap}), holding its items in the
 * order a Native dump has them: each scalar item is a {@code name: value} entry, each {@code IsA}
 * marker an {@code IsA: <class>} entry, and each nested Object an entry whose key is the item's name.
 * A name may occur more than once in a mapping, as it may in a Native dump.
 *
 * <p>The items written, and the {@code IsA} markers, are those a Native dump at the same Full has,
 * but an item a dump writes as a comment is not written, although it counts as written in deciding
 * whether the next marker is.
 */
// C: yamlchan.c Write (:2333), its NATIVE branch, WriteBegin (:19887), WriteEnd (:20078), WriteIsA
// (:20358), WriteObject (:20436), WriteInt (:20128), WriteInt64 (:20243), WriteDouble (:19961),
// WriteString (:20570) and Use (:15605).
final class YamlNativeWriter {

    private YamlNativeWriter() {}

    /** Writes the document of the Object {@code node} describes, with the Full {@code full}. */
    static void write(NativeNode node, YamlEmitter out, int full) throws IOException {
        out.startDocument();
        out.startMapping(null, null);
        writeObject(out, "", node, full);
        out.endMapping();
        out.endDocument();
    }

    /** Writes an Object under {@code key}, or under its class name if that is empty. */
    private static void writeObject(YamlEmitter out, String key, NativeNode node, int full) throws IOException {
        out.startMapping(key.isEmpty() ? node.className : key, node.className);
        boolean itemsWritten = false;
        for (NativeNode.Item item : node.items) {
            if (item.isIsA()) {
                if (NativeWriter.writesIsA(itemsWritten, full)) {
                    out.string("IsA", item.value.stringValue, false);
                }
                itemsWritten = false;
            } else if (NativeWriter.use(item.set, item.helpful, full)) {
                // C would write an unset Object as an empty mapping, but no class has one.
                if (item.set) {
                    writeItem(out, item, full);
                }
                itemsWritten = true;
            }
        }
        out.endMapping();
    }

    private static void writeItem(YamlEmitter out, NativeNode.Item item, int full) throws IOException {
        NativeNode.Value value = item.value;
        switch (value.kind) {
            case INT:
                out.number(item.key, value.intValue);
                break;
            case DOUBLE:
                out.number(item.key, value.doubleValue, true);
                break;
            case STRING:
                out.string(item.key, value.stringValue, true);
                break;
            case OBJECT:
                NativeNode child = value.object;
                writeObject(out, item.key, child, child.fullCapped && full <= 0 ? -1 : full);
                break;
            default:
                throw Ast.err(AstException.AST__INTER, "YamlNativeWriter: unknown value kind " + value.kind + ".");
        }
    }
}
