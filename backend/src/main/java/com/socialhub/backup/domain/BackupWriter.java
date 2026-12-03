package com.socialhub.backup.domain;

import java.io.IOException;
import java.io.OutputStream;

@FunctionalInterface
public interface BackupWriter {
    void writeTo(OutputStream out) throws IOException;
}
