if (config.mode === 'production') {
    const limit = 352 * 1024;
    config.performance = { hints: 'error', maxAssetSize: limit, maxEntrypointSize: limit };
}
