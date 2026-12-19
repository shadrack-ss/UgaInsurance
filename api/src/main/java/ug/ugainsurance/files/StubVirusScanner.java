package ug.ugainsurance.files;

import org.springframework.stereotype.Component;

/** Marks every file clean. Not a scanner: replace before real clients upload anything. */
@Component
class StubVirusScanner implements VirusScanner {

    @Override
    public String scan(byte[] bytes) {
        return "clean";
    }
}
