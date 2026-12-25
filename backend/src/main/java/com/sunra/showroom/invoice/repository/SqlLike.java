package com.sunra.showroom.invoice.repository;

/** Builds LIKE patterns from user input, so '%' and '_' typed by a user match literally. */
final class SqlLike {

    private SqlLike() {}

    static String escape(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /** "abc" -> "abc%" (can use a B-tree index) */
    static String startsWith(String value) {
        return escape(value) + "%";
    }

    /** "abc" -> "%abc%" (full scan of the filtered rows) */
    static String contains(String value) {
        return "%" + escape(value) + "%";
    }
}
