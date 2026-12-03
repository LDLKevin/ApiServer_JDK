package com.eitc.apiserver.core;

/**
 * A file part of a {@code multipart/form-data} request, held in memory. The framework
 * never stores it; saving it (DB BLOB or disk) and checking its type are the handler's job.
 *
 * @param fileName    the client's file name without any directory, e.g. {@code "報表.pdf"}
 * @param contentType the part's Content-Type as sent by the client, or {@code null}; not verified
 * @param content     the bytes
 */
public record UploadedFile(String fileName, String contentType, byte[] content) {

    /** Size in bytes. */
    public int size() {
        return content.length;
    }

    @Override
    public String toString() {
        return "<file " + fileName + ", " + content.length + " bytes, " + contentType + ">";
    }
}
