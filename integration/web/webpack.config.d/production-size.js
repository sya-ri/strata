if (config.mode === 'production') {
    const limit = 536 * 1024;
    config.performance = { hints: 'error', maxAssetSize: limit, maxEntrypointSize: limit };
}
