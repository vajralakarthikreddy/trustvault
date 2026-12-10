package com.trustvault.vault;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

import org.bson.Document;
import org.bson.types.ObjectId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import com.mongodb.client.gridfs.GridFSBucket;
import com.mongodb.client.gridfs.GridFSBuckets;
import com.mongodb.client.gridfs.GridFSDownloadStream;
import com.mongodb.client.gridfs.model.GridFSUploadOptions;

/**
 * File bytes in MongoDB GridFS (bucket "vault"). Kept in the database rather than on disk
 * or S3 so there is no public URL, no presigned link that outlives a revoke, and nothing
 * is lost when the server restarts. Bytes only leave through DocumentService after the
 * Gatekeeper has said yes.
 */
@Component
public class FileStore {

    private static final Logger log = LoggerFactory.getLogger(FileStore.class);
    private static final String BUCKET = "vault";

    private final MongoTemplate mongo;

    public FileStore(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    /** Stores the bytes; the GridFS filename is our document id, never the user's file name. */
    public String put(String documentId, byte[] bytes, String contentType) {
        GridFSUploadOptions options = new GridFSUploadOptions()
                .metadata(new Document("documentId", documentId).append("contentType", contentType));
        ObjectId id = bucket().uploadFromStream(documentId, new ByteArrayInputStream(bytes), options);
        return id.toHexString();
    }

    public byte[] read(String gridFsId) {
        try (GridFSDownloadStream in = bucket().openDownloadStream(new ObjectId(gridFsId))) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read stored file", e);
        }
    }

    public InputStream open(String gridFsId) {
        return bucket().openDownloadStream(new ObjectId(gridFsId));
    }

    public void deleteQuietly(String gridFsId) {
        if (gridFsId == null) {
            return;
        }
        try {
            bucket().delete(new ObjectId(gridFsId));
        } catch (RuntimeException e) {
            log.warn("Could not delete stored file {}: {}", gridFsId, e.getMessage());
        }
    }

    private GridFSBucket bucket() {
        return GridFSBuckets.create(mongo.getDb(), BUCKET);
    }
}
