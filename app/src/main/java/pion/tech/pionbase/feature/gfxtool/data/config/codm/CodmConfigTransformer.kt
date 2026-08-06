package pion.tech.pionbase.feature.gfxtool.data.config.codm

import org.w3c.dom.Element
import pion.tech.pionbase.feature.gfxtool.data.config.IniDocument
import pion.tech.pionbase.feature.gfxtool.domain.model.ConfigError
import pion.tech.pionbase.feature.gfxtool.domain.model.GameConfig
import pion.tech.pionbase.feature.gfxtool.domain.model.GameId
import pion.tech.pionbase.feature.gfxtool.domain.model.GfxResult
import pion.tech.pionbase.feature.gfxtool.domain.parser.GameConfigTransformer
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

class CodmConfigTransformer
    @Inject
    constructor() : GameConfigTransformer {
        override val gameId = GameId.CALL_OF_DUTY_MOBILE

        override fun transform(
            original: ByteArray,
            config: GameConfig,
        ): GfxResult<ByteArray> {
            val settings =
                (config as? GameConfig.CallOfDutyMobile)?.settings
                    ?: return GfxResult.Failure(ConfigError.INVALID_VALUE)
            if (original.isEmpty()) return GfxResult.Failure(ConfigError.EMPTY_FILE)
            return if (original.toString(Charsets.UTF_8).trimStart().startsWith("<")) {
                transformXml(original, settings.fps, settings.renderingQuality, settings.shadowsEnabled)
            } else {
                val document =
                    IniDocument.parse(original)
                        ?: return GfxResult.Failure(ConfigError.CORRUPTED)
                document.put("FrameRate", settings.fps.toString())
                document.put("GraphicsQuality", settings.renderingQuality.toString())
                document.put("Shadows", if (settings.shadowsEnabled) "1" else "0")
                GfxResult.Success(document.encode())
            }
        }

        private fun transformXml(
            original: ByteArray,
            fps: Int,
            quality: Int,
            shadowsEnabled: Boolean,
        ): GfxResult<ByteArray> =
            try {
                val factory =
                    DocumentBuilderFactory.newInstance().apply {
                        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                        setFeature("http://xml.org/sax/features/external-general-entities", false)
                        setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                        setAttribute(ACCESS_EXTERNAL_DTD, "")
                        setAttribute(ACCESS_EXTERNAL_SCHEMA, "")
                        isExpandEntityReferences = false
                    }
                val document = factory.newDocumentBuilder().parse(ByteArrayInputStream(original))
                val root = document.documentElement ?: return GfxResult.Failure(ConfigError.CORRUPTED)
                upsert(root, "FrameRate", fps.toString())
                upsert(root, "GraphicsQuality", quality.toString())
                upsert(root, "Shadows", if (shadowsEnabled) "1" else "0")
                val output = ByteArrayOutputStream()
                TransformerFactory
                    .newInstance()
                    .apply {
                        setAttribute(ACCESS_EXTERNAL_DTD, "")
                        setAttribute(ACCESS_EXTERNAL_STYLESHEET, "")
                    }.newTransformer()
                    .apply { setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no") }
                    .transform(DOMSource(document), StreamResult(output))
                GfxResult.Success(output.toByteArray())
            } catch (_: Exception) {
                GfxResult.Failure(ConfigError.CORRUPTED)
            }

        private fun upsert(
            root: Element,
            key: String,
            value: String,
        ) {
            val existing = root.getElementsByTagName(key).item(0) as? Element
            if (existing != null) {
                existing.textContent = value
            } else {
                root.appendChild(root.ownerDocument.createElement(key).apply { textContent = value })
            }
        }

        private companion object {
            const val ACCESS_EXTERNAL_DTD = "http://javax.xml.XMLConstants/property/accessExternalDTD"
            const val ACCESS_EXTERNAL_SCHEMA = "http://javax.xml.XMLConstants/property/accessExternalSchema"
            const val ACCESS_EXTERNAL_STYLESHEET = "http://javax.xml.XMLConstants/property/accessExternalStylesheet"
        }
    }
