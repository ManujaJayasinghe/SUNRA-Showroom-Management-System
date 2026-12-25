package com.sunra.showroom.invoice.controller;

import com.sunra.showroom.invoice.service.DocumentContent;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

final class FileResponses {

    static final String CHECKSUM_HEADER = "X-Content-SHA256";

    private FileResponses() {}

    /** Streams a verified document; the checksum header lets clients re-check the bytes. */
    static ResponseEntity<byte[]> file(DocumentContent dc, boolean inline) {
        ContentDisposition disposition = (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(dc.document().fileName()) // generated names are plain ASCII (INV-2026-000123.pdf)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(dc.document().mimeType()))
                .contentLength(dc.content().length)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header(CHECKSUM_HEADER, dc.document().checksumSha256())
                .eTag("\"" + dc.document().checksumSha256() + "\"")
                .cacheControl(CacheControl.noStore())
                .body(dc.content());
    }
}
