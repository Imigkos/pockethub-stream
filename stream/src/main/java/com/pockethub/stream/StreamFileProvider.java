package com.pockethub.stream;

import androidx.core.content.FileProvider;

/**
 * PocketHub's app already declares androidx's FileProvider, and a manifest can declare a provider
 * class only once. Artemis's own provider (authority "<applicationId>.fileprovider") gets this
 * empty subclass instead, so both providers keep their own authority and paths.
 */
public class StreamFileProvider extends FileProvider {
}
