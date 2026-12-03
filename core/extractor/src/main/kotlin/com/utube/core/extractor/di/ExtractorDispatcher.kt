package com.utube.core.extractor.di

import javax.inject.Qualifier

/** Dispatcher for blocking extractor work (network + JS evaluation). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ExtractorDispatcher
