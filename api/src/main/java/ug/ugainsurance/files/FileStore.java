package ug.ugainsurance.files;

import java.io.IOException;

/**
 * Where file bytes live. The demo keeps them on local disk; the insurer's S3-compatible storage
 * plugs in here later without touching the modules (plan: "mock outside services, keep the
 * interfaces").
 */
public interface FileStore {

    void put(String key, byte[] bytes) throws IOException;

    byte[] get(String key) throws IOException;
}
