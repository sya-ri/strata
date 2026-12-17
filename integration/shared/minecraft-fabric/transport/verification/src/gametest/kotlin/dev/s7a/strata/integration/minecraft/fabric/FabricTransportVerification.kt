package dev.s7a.strata.integration.minecraft.fabric

/**
 * Runs the standalone dedicated-server exchange on the verification thread when the launcher selects it.
 * Returns false for ordinary clients so their entire loaded suite, including the integrated server, still runs.
 */
internal fun MinecraftLoadedTestContext.runDedicatedTransportIfRequested(): Boolean {
    if (System.getProperty("strata.fabric.transportOnly").toBoolean().not()) return false
    require(System.getProperty("strata.fabric.address").isNullOrBlank().not())
    require(System.getProperty("strata.fabric.run").isNullOrBlank().not())
    restoreDefaultGameOptions()
    RemoteNativeGameTest.run(this)
    return true
}
