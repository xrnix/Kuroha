package app.kuroha.core.util

interface CloseableSequence<T> : Sequence<T>, AutoCloseable
