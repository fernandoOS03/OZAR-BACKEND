package com.zendov.shared.utils;

/**
 * CharSequence con límite de tiempo para prevenir ataques de Denegación de Servicio por
 * Expresiones Regulares (ReDoS - M-09).
 *
 * Durante la evaluación de expresiones regulares con backtracking catastrófico, el motor de regex
 * invoca repetidamente {@link #charAt(int)}. Si el tiempo de CPU transcurrido supera el umbral
 * especificado, se aborta la ejecución lanzando una {@link RegexTimeoutException}.
 */
public class TimeBoundedCharSequence implements CharSequence {

    private final CharSequence delegate;
    private final long deadlineNano;
    private final long timeoutMillis;

    public TimeBoundedCharSequence(CharSequence delegate, long timeoutMillis) {
        this.delegate = delegate != null ? delegate : "";
        this.timeoutMillis = timeoutMillis;
        this.deadlineNano = System.nanoTime() + (timeoutMillis * 1_000_000L);
    }

    private TimeBoundedCharSequence(CharSequence delegate, long deadlineNano, long timeoutMillis) {
        this.delegate = delegate != null ? delegate : "";
        this.deadlineNano = deadlineNano;
        this.timeoutMillis = timeoutMillis;
    }

    @Override
    public int length() {
        return delegate.length();
    }

    @Override
    public char charAt(int index) {
        if (System.nanoTime() > deadlineNano) {
            throw new RegexTimeoutException("La evaluación de la expresión regular excedió el tiempo límite de " + timeoutMillis + "ms");
        }
        return delegate.charAt(index);
    }

    @Override
    public CharSequence subSequence(int start, int end) {
        return new TimeBoundedCharSequence(delegate.subSequence(start, end), this.deadlineNano, this.timeoutMillis);
    }

    @Override
    public String toString() {
        return delegate.toString();
    }

    public static class RegexTimeoutException extends RuntimeException {
        public RegexTimeoutException(String message) {
            super(message);
        }
    }
}
