package com.healingmap.security;

// 로그 기록용 입력 정화 — 제어문자·개행 제거 + 길이 상한(로그 위조·증폭 방지)
public final class LogSafe {

    private static final int MAX_LEN = 64;

    private LogSafe() {}

    public static String of(String s) {
        if (s == null) return "-";
        String t = s.replaceAll("\\p{Cntrl}", "?");
        return t.length() > MAX_LEN ? t.substring(0, MAX_LEN) + "..." : t;
    }
}
