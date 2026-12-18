package dev.s7a.strata.integration.docs.skill

// showcase-source-begin:skill-artwork
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Image
import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextStyle
import dev.s7a.strata.component.UiScope
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.HorizontalAlignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.fillMaxWidth
import dev.s7a.strata.modifier.height
import dev.s7a.strata.modifier.scaleToFit
import dev.s7a.strata.text.UiText

/**
 * Fits the complete scene in a band on a light panel.
 * The caller supplies the scene's natural dimensions and a localized name.
 */
internal fun UiScope.destinationPreview(
    scene: ImageSource,
    sceneSize: IntSize,
    name: UiText,
    modifier: Modifier = Modifier,
) {
    Column(modifier, spacing = 4, horizontalAlignment = HorizontalAlignment.Center) {
        Image(
            scene,
            modifier = Modifier.fillMaxWidth().height(48).scaleToFit(sceneSize, allowUpscaling = true),
        )
        Text(name, style = TextStyle.ContainerLabel)
    }
}
// showcase-source-end:skill-artwork
