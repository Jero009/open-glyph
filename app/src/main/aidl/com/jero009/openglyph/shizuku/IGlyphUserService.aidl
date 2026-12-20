package com.jero009.openglyph.shizuku;

interface IGlyphUserService {
    /** Runs one shell command as the shell uid (via Shizuku); returns stdout+stderr. */
    String runCommand(String command);

    /** Stops the user service process. */
    void exit();
}
