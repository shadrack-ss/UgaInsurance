package ug.ugainsurance.files;

/**
 * Scans every upload (SDD 5.2.3 iv). The demo stub marks files clean; ClamAV or the insurer's
 * scanner replaces it later.
 */
public interface VirusScanner {

    /** "clean", "infected" or "failed". */
    String scan(byte[] bytes);
}
