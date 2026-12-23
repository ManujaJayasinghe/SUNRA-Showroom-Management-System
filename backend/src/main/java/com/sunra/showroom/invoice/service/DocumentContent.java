package com.sunra.showroom.invoice.service;

import com.sunra.showroom.invoice.dto.DocumentDto;

/** A document whose bytes have just been checked against the stored SHA-256. */
public record DocumentContent(DocumentDto document, byte[] content) {
}
