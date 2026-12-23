package com.example.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.model.RoutesCatalog
import com.example.data.model.Shop
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

const val XLSX_MIME_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

private const val QR_EMU_SIZE = 857250L // ~90px / ~2.38cm square, fits cleanly inside an 82pt x 19-char cell
private const val QR_OFFSET_X = 114300L
private const val QR_OFFSET_Y = 57150L
private const val QR_ROW_HEIGHT_PT = 82

fun buildPackingExcelFileName(
  snapshot: PackingDashboardSnapshot,
  selectedRouteId: String,
  now: Date = Date(),
): String {
  val routeSlug = when {
    snapshot.selectedRoute != null -> snapshot.selectedRoute.id
    selectedRouteId == RoutesCatalog.UNALLOCATED -> "Unassigned"
    else -> "All_Routes"
  }.replace(Regex("""[^A-Za-z0-9_-]"""), "_")
  val dateTag = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(now)
  return "Homely_Dispatch_${routeSlug}_$dateTag.xlsx"
}

/**
 * Resolves the scannable Google Maps navigation URL for a shop delivery stop.
 * Priority: explicit shop maps link -> GPS coordinates -> address/shop query search.
 */
fun buildShopNavigationUrl(slip: ShopPackingSlip): String {
  val shop = slip.shop
  val explicitLink = shop?.mapsLink?.trim().orEmpty()
  if (
    explicitLink.startsWith("https://", ignoreCase = true) ||
    explicitLink.startsWith("http://", ignoreCase = true) ||
    explicitLink.startsWith("geo:", ignoreCase = true)
  ) {
    return explicitLink
  }
  if (shop != null && hasValidGps(shop)) {
    return String.format(
      Locale.US,
      "https://www.google.com/maps/dir/?api=1&destination=%.6f,%.6f&travelmode=driving",
      shop.latitude,
      shop.longitude,
    )
  }
  val query = buildString {
    append(slip.order.shopName.trim())
    if (!shop?.address.isNullOrBlank()) {
      append(", ").append(shop!!.address.trim())
    }
    if (!shop?.pinCode.isNullOrBlank()) {
      append(" ").append(shop!!.pinCode.trim())
    }
  }.ifBlank { "Shop ${slip.order.shopCode}" }
  return "https://www.google.com/maps/search/?api=1&query=${URLEncoder.encode(query, "UTF-8")}"
}

/**
 * Resolves a multi-stop Google Maps driving route URL ordered from delivery stop #1 -> #N
 * so the driver can scan one QR at departure to load the corridor route.
 */
fun buildRouteNavigationUrl(shopSlips: List<ShopPackingSlip>): String? {
  if (shopSlips.isEmpty()) return null
  val orderedForDriver = sortSlipsForDriverDelivery(shopSlips)
  val gpsStops = orderedForDriver.mapNotNull { slip ->
    val shop = slip.shop
    if (shop != null && hasValidGps(shop)) shop else null
  }
  if (gpsStops.isNotEmpty()) {
    val destination = gpsStops.last()
    val waypoints = gpsStops.dropLast(1).take(18)
    val base = String.format(
      Locale.US,
      "https://www.google.com/maps/dir/?api=1&destination=%.6f,%.6f",
      destination.latitude,
      destination.longitude,
    )
    val waypointsParam = if (waypoints.isNotEmpty()) {
      val encodedStops = waypoints.joinToString("%7C") { stop ->
        String.format(Locale.US, "%.6f,%.6f", stop.latitude, stop.longitude)
      }
      "&waypoints=$encodedStops"
    } else {
      ""
    }
    return "$base$waypointsParam&travelmode=driving"
  }
  return buildShopNavigationUrl(orderedForDriver.first())
}

private fun hasValidGps(shop: Shop): Boolean =
  shop.latitude != 0.0 || shop.longitude != 0.0

private fun sortSlipsForDriverDelivery(slips: List<ShopPackingSlip>): List<ShopPackingSlip> =
  slips.sortedWith(
    compareBy<ShopPackingSlip>(
      { if (it.deliveryStopNumber > 0) 0 else 1 },
      { if (it.deliveryStopNumber > 0) it.deliveryStopNumber else it.packOrderNumber },
      { it.packOrderNumber },
    ),
  )

/**
 * Renders a crisp, ISO-15948 compliant 8-bit grayscale PNG QR code using ZXing without relying
 * on Android Bitmap APIs so it works identically on-device and in headless JVM tests.
 */
fun generateQrCodePngBytes(
  content: String,
  targetSizePx: Int = 200,
): ByteArray {
  val size = targetSizePx.coerceIn(120, 400)
  val hints = mapOf(
    EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
    EncodeHintType.MARGIN to 2,
    EncodeHintType.CHARACTER_SET to "UTF-8",
  )
  val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
  val width = matrix.width
  val height = matrix.height

  val rawScanlines = ByteArray(height * (width + 1))
  var pos = 0
  for (y in 0 until height) {
    rawScanlines[pos++] = 0 // Filter type None
    for (x in 0 until width) {
      rawScanlines[pos++] = if (matrix.get(x, y)) 0x00.toByte() else 0xFF.toByte()
    }
  }

  val compressed = ByteArrayOutputStream()
  val deflater = Deflater(Deflater.BEST_SPEED)
  try {
    deflater.setInput(rawScanlines)
    deflater.finish()
    val buffer = ByteArray(4096)
    while (!deflater.finished()) {
      val count = deflater.deflate(buffer)
      if (count > 0) compressed.write(buffer, 0, count)
    }
  } finally {
    deflater.end()
  }

  val pngOut = ByteArrayOutputStream()
  DataOutputStream(pngOut).use { dos ->
    // PNG magic bytes
    dos.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))

    // IHDR chunk (8-bit grayscale)
    val ihdr = ByteArrayOutputStream(13)
    DataOutputStream(ihdr).use { h ->
      h.writeInt(width)
      h.writeInt(height)
      h.writeByte(8) // bit depth
      h.writeByte(0) // color type: Grayscale
      h.writeByte(0) // compression
      h.writeByte(0) // filter
      h.writeByte(0) // interlace
    }
    writePngChunk(dos, "IHDR", ihdr.toByteArray())
    writePngChunk(dos, "IDAT", compressed.toByteArray())
    writePngChunk(dos, "IEND", ByteArray(0))
  }
  return pngOut.toByteArray()
}

private fun writePngChunk(out: DataOutputStream, type: String, data: ByteArray) {
  val typeBytes = type.toByteArray(Charsets.US_ASCII)
  out.writeInt(data.size)
  out.write(typeBytes)
  if (data.isNotEmpty()) {
    out.write(data)
  }
  val crc = CRC32()
  crc.update(typeBytes)
  if (data.isNotEmpty()) {
    crc.update(data)
  }
  out.writeInt(crc.value.toInt())
}

private data class SheetQrPlacement(
  val mediaEntryName: String,
  val colZeroBased: Int,
  val rowZeroBased: Int,
  val caption: String,
)

private data class MediaQrAsset(
  val entryPath: String,
  val pngBytes: ByteArray,
)

fun buildPackingExcelBytes(
  snapshot: PackingDashboardSnapshot,
  selectedRouteId: String,
  now: Date = Date(),
): ByteArray {
  val sharedStrings = SharedStringsTable()
  val mediaAssets = LinkedHashMap<String, MediaQrAsset>()
  val sheet1Placements = mutableListOf<SheetQrPlacement>()
  val sheet2Placements = mutableListOf<SheetQrPlacement>()

  fun registerQr(mediaFileName: String, url: String): String {
    val entryPath = "xl/media/$mediaFileName"
    mediaAssets.getOrPut(mediaFileName) {
      MediaQrAsset(
        entryPath = entryPath,
        pngBytes = generateQrCodePngBytes(url),
      )
    }
    return mediaFileName
  }

  val routeNavUrl = buildRouteNavigationUrl(snapshot.shopSlips)
  val routeQrFileName = routeNavUrl?.let { registerQr("qr_route.png", it) }

  val shopQrFileNames = LinkedHashMap<String, String>()
  snapshot.shopSlips.forEachIndexed { idx, slip ->
    val stopTag = if (slip.deliveryStopNumber > 0) slip.deliveryStopNumber else idx + 1
    val safeOrderKey = slip.order.id.replace(Regex("""[^A-Za-z0-9_-]"""), "_").take(24)
    val fileName = "qr_shop_${idx + 1}_stop${stopTag}_${safeOrderKey}.png"
    shopQrFileNames[slip.order.id] = registerQr(fileName, buildShopNavigationUrl(slip))
  }

  val sheet1Xml = buildSummaryAndShopsSheetXml(
    snapshot = snapshot,
    selectedRouteId = selectedRouteId,
    now = now,
    sharedStrings = sharedStrings,
    routeQrFileName = routeQrFileName,
    shopQrFileNames = shopQrFileNames,
    placementsOut = sheet1Placements,
  )
  val sheet2Xml = buildDriverDeliverySheetXml(
    snapshot = snapshot,
    selectedRouteId = selectedRouteId,
    now = now,
    sharedStrings = sharedStrings,
    routeQrFileName = routeQrFileName,
    shopQrFileNames = shopQrFileNames,
    placementsOut = sheet2Placements,
  )
  val sharedStringsXml = sharedStrings.buildXml()

  val hasDrawing1 = sheet1Placements.isNotEmpty()
  val hasDrawing2 = sheet2Placements.isNotEmpty()

  val out = ByteArrayOutputStream()
  ZipOutputStream(out).use { zip ->
    fun putBytes(path: String, bytes: ByteArray) {
      zip.putNextEntry(ZipEntry(path))
      zip.write(bytes)
      zip.closeEntry()
    }

    fun putXml(path: String, xml: String) {
      putBytes(path, xml.toByteArray(Charsets.UTF_8))
    }

    putXml("[Content_Types].xml", buildContentTypesXml(hasDrawing1, hasDrawing2))
    putXml("_rels/.rels", buildRootRelsXml())
    putXml("xl/workbook.xml", buildWorkbookXml())
    putXml("xl/_rels/workbook.xml.rels", buildWorkbookRelsXml())
    putXml("xl/styles.xml", buildStylesXml())
    putXml("xl/sharedStrings.xml", sharedStringsXml)
    putXml("xl/worksheets/sheet1.xml", sheet1Xml)
    putXml("xl/worksheets/sheet2.xml", sheet2Xml)

    if (hasDrawing1) {
      putXml("xl/worksheets/_rels/sheet1.xml.rels", buildWorksheetDrawingRelsXml("../drawings/drawing1.xml"))
      val (drawingXml, drawingRelsXml) = buildDrawingAndRelsXml(sheet1Placements)
      putXml("xl/drawings/drawing1.xml", drawingXml)
      putXml("xl/drawings/_rels/drawing1.xml.rels", drawingRelsXml)
    }

    if (hasDrawing2) {
      putXml("xl/worksheets/_rels/sheet2.xml.rels", buildWorksheetDrawingRelsXml("../drawings/drawing2.xml"))
      val (drawingXml, drawingRelsXml) = buildDrawingAndRelsXml(sheet2Placements)
      putXml("xl/drawings/drawing2.xml", drawingXml)
      putXml("xl/drawings/_rels/drawing2.xml.rels", drawingRelsXml)
    }

    mediaAssets.values.forEach { asset ->
      putBytes(asset.entryPath, asset.pngBytes)
    }
  }
  return out.toByteArray()
}

fun writePackingExcelToCache(
  context: Context,
  snapshot: PackingDashboardSnapshot,
  selectedRouteId: String,
  now: Date = Date(),
): Pair<File, Uri> {
  val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
  val file = File(exportDir, buildPackingExcelFileName(snapshot, selectedRouteId, now))
  file.writeBytes(buildPackingExcelBytes(snapshot, selectedRouteId, now))
  val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
  return file to uri
}

fun exportPackingExcel(
  context: Context,
  snapshot: PackingDashboardSnapshot,
  selectedRouteId: String,
  preferOpenViewer: Boolean,
): Result<File> = runCatching {
  val (file, uri) = writePackingExcelToCache(context, snapshot, selectedRouteId)
  val title = "Homely Dispatch & QR Sheet (.xlsx)"

  if (preferOpenViewer) {
    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, XLSX_MIME_TYPE)
      clipData = ClipData.newRawUri(title, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      if (context !is Activity) {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    }
    val viewers = context.packageManager.queryIntentActivities(
      viewIntent,
      PackageManager.MATCH_DEFAULT_ONLY,
    )
    if (viewers.isNotEmpty()) {
      viewers.forEach { info ->
        runCatching {
          context.grantUriPermission(
            info.activityInfo.packageName,
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
          )
        }
      }
      if (viewers.size == 1) {
        context.startActivity(viewIntent)
      } else {
        val chooser = Intent.createChooser(viewIntent, title).apply {
          clipData = ClipData.newRawUri(title, uri)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          if (context !is Activity) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        }
        context.startActivity(chooser)
      }
      return@runCatching file
    }
  }

  val shareIntent = Intent(Intent.ACTION_SEND).apply {
    type = XLSX_MIME_TYPE
    putExtra(Intent.EXTRA_STREAM, uri)
    putExtra(Intent.EXTRA_SUBJECT, title)
    putExtra(
      Intent.EXTRA_TEXT,
      "Homely by Homie Packing & Driver Sheet (${snapshot.totalShopsCount} stops, ${snapshot.totalOrderedPacks} packets) with embedded QR navigation codes.",
    )
    clipData = ClipData.newRawUri(title, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  }
  val chooser = Intent.createChooser(shareIntent, title).apply {
    clipData = ClipData.newRawUri(title, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    if (context !is Activity) {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }
  context.startActivity(chooser)
  file
}

private fun buildContentTypesXml(hasDrawing1: Boolean, hasDrawing2: Boolean): String = buildString {
  append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
  append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">\n")
  append("  <Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>\n")
  append("  <Default Extension=\"xml\" ContentType=\"application/xml\"/>\n")
  append("  <Default Extension=\"png\" ContentType=\"image/png\"/>\n")
  append("  <Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>\n")
  append("  <Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>\n")
  append("  <Override PartName=\"/xl/worksheets/sheet2.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>\n")
  append("  <Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>\n")
  append("  <Override PartName=\"/xl/sharedStrings.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml\"/>\n")
  if (hasDrawing1) {
    append("  <Override PartName=\"/xl/drawings/drawing1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.drawing+xml\"/>\n")
  }
  if (hasDrawing2) {
    append("  <Override PartName=\"/xl/drawings/drawing2.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.drawing+xml\"/>\n")
  }
  append("</Types>")
}

private fun buildRootRelsXml(): String = buildString {
  append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
  append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n")
  append("  <Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>\n")
  append("</Relationships>")
}

private fun buildWorkbookXml(): String = buildString {
  append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
  append("<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">\n")
  append("  <fileVersion appName=\"xl\" lastEdited=\"7\" lowestEdited=\"7\" rupBuild=\"27425\"/>\n")
  append("  <bookViews><workbookView xWindow=\"0\" yWindow=\"0\" windowWidth=\"24000\" windowHeight=\"15000\"/></bookViews>\n")
  append("  <sheets>\n")
  append("    <sheet name=\"Packing List\" sheetId=\"1\" r:id=\"rId1\"/>\n")
  append("    <sheet name=\"Driver Delivery\" sheetId=\"2\" r:id=\"rId2\"/>\n")
  append("  </sheets>\n")
  append("  <calcPr calcId=\"191029\"/>\n")
  append("</workbook>")
}

private fun buildWorkbookRelsXml(): String = buildString {
  append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
  append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n")
  append("  <Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>\n")
  append("  <Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet2.xml\"/>\n")
  append("  <Relationship Id=\"rId3\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>\n")
  append("  <Relationship Id=\"rId4\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings\" Target=\"sharedStrings.xml\"/>\n")
  append("</Relationships>")
}

private fun buildWorksheetDrawingRelsXml(drawingTarget: String): String = buildString {
  append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
  append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n")
  append("  <Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing\" Target=\"")
  append(escapeXml(drawingTarget))
  append("\"/>\n")
  append("</Relationships>")
}

private fun buildDrawingAndRelsXml(placements: List<SheetQrPlacement>): Pair<String, String> {
  val distinctFiles = placements.map { it.mediaEntryName }.distinct()
  val relIdByFile = distinctFiles.mapIndexed { idx, fileName -> fileName to "rId${idx + 1}" }.toMap()

  val drawingXml = buildString {
    append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
    append("<xdr:wsDr xmlns:xdr=\"http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing\" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">\n")
    placements.forEachIndexed { idx, p ->
      val relId = relIdByFile.getValue(p.mediaEntryName)
      val picId = idx + 1
      append("  <xdr:oneCellAnchor>\n")
      append("    <xdr:from>\n")
      append("      <xdr:col>").append(p.colZeroBased).append("</xdr:col>\n")
      append("      <xdr:colOff>").append(QR_OFFSET_X).append("</xdr:colOff>\n")
      append("      <xdr:row>").append(p.rowZeroBased).append("</xdr:row>\n")
      append("      <xdr:rowOff>").append(QR_OFFSET_Y).append("</xdr:rowOff>\n")
      append("    </xdr:from>\n")
      append("    <xdr:ext cx=\"").append(QR_EMU_SIZE).append("\" cy=\"").append(QR_EMU_SIZE).append("\"/>\n")
      append("    <xdr:pic>\n")
      append("      <xdr:nvPicPr>\n")
      append("        <xdr:cNvPr id=\"").append(picId).append("\" name=\"QR_").append(picId).append("\" descr=\"")
      append(escapeXml(p.caption)).append("\"/>\n")
      append("        <xdr:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></xdr:cNvPicPr>\n")
      append("      </xdr:nvPicPr>\n")
      append("      <xdr:blipFill>\n")
      append("        <a:blip r:embed=\"").append(relId).append("\"/>\n")
      append("        <a:stretch><a:fillRect/></a:stretch>\n")
      append("      </xdr:blipFill>\n")
      append("      <xdr:spPr>\n")
      append("        <a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"").append(QR_EMU_SIZE).append("\" cy=\"").append(QR_EMU_SIZE).append("\"/></a:xfrm>\n")
      append("        <a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom>\n")
      append("      </xdr:spPr>\n")
      append("    </xdr:pic>\n")
      append("    <xdr:clientData/>\n")
      append("  </xdr:oneCellAnchor>\n")
    }
    append("</xdr:wsDr>")
  }

  val relsXml = buildString {
    append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
    append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n")
    distinctFiles.forEach { fileName ->
      val relId = relIdByFile.getValue(fileName)
      append("  <Relationship Id=\"").append(relId)
        .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"../media/")
        .append(escapeXml(fileName)).append("\"/>\n")
    }
    append("</Relationships>")
  }

  return drawingXml to relsXml
}

private fun buildStylesXml(): String = buildString {
  // Style indices:
  // 0: Normal
  // 1: Document Title (14pt Bold Dark Green)
  // 2: Section Banner (11pt Bold Green on soft green tint, bordered)
  // 3: Table Column Header (11pt Bold White on Dark Green, bordered, centered wrap)
  // 4: Standard Cell (11pt bordered, wrapText + vertical center)
  // 5: Sub-header / Highlight Cell (11pt Bold Green on pale green, bordered, wrapText)
  // 6: Subtitle Metadata (10pt Gray)
  // 7: Wrap Centered Cell (10pt bordered, horizontal center, vertical center, wrapText)
  append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
  append("<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">\n")
  append("  <fonts count=\"5\">\n")
  append("    <font><sz val=\"11\"/><color rgb=\"FF1F2937\"/><name val=\"Calibri\"/></font>\n")
  append("    <font><b/><sz val=\"14\"/><color rgb=\"FF0D472A\"/><name val=\"Calibri\"/></font>\n")
  append("    <font><b/><sz val=\"11\"/><color rgb=\"FF1B5E20\"/><name val=\"Calibri\"/></font>\n")
  append("    <font><b/><sz val=\"11\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font>\n")
  append("    <font><sz val=\"10\"/><color rgb=\"FF4B5563\"/><name val=\"Calibri\"/></font>\n")
  append("  </fonts>\n")
  append("  <fills count=\"5\">\n")
  append("    <fill><patternFill patternType=\"none\"/></fill>\n")
  append("    <fill><patternFill patternType=\"gray125\"/></fill>\n")
  append("    <fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFE8F5E9\"/></patternFill></fill>\n")
  append("    <fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF1B5E20\"/></patternFill></fill>\n")
  append("    <fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFF1F8E9\"/></patternFill></fill>\n")
  append("  </fills>\n")
  append("  <borders count=\"2\">\n")
  append("    <border><left/><right/><top/><bottom/><diagonal/></border>\n")
  append("    <border>\n")
  append("      <left style=\"thin\"><color rgb=\"FFD1D5DB\"/></left>\n")
  append("      <right style=\"thin\"><color rgb=\"FFD1D5DB\"/></right>\n")
  append("      <top style=\"thin\"><color rgb=\"FFD1D5DB\"/></top>\n")
  append("      <bottom style=\"thin\"><color rgb=\"FFD1D5DB\"/></bottom>\n")
  append("      <diagonal/>\n")
  append("    </border>\n")
  append("  </borders>\n")
  append("  <cellStyleXfs count=\"1\">\n")
  append("    <xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/>\n")
  append("  </cellStyleXfs>\n")
  append("  <cellXfs count=\"8\">\n")
  append("    <xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>\n")
  append("    <xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyAlignment=\"1\"><alignment vertical=\"center\"/></xf>\n")
  append("    <xf numFmtId=\"0\" fontId=\"2\" fillId=\"2\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment vertical=\"center\" wrapText=\"1\"/></xf>\n")
  append("    <xf numFmtId=\"0\" fontId=\"3\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\" wrapText=\"1\"/></xf>\n")
  append("    <xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyBorder=\"1\" applyAlignment=\"1\"><alignment vertical=\"center\" wrapText=\"1\"/></xf>\n")
  append("    <xf numFmtId=\"0\" fontId=\"2\" fillId=\"4\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment vertical=\"center\" wrapText=\"1\"/></xf>\n")
  append("    <xf numFmtId=\"0\" fontId=\"4\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyAlignment=\"1\"><alignment vertical=\"center\" wrapText=\"1\"/></xf>\n")
  append("    <xf numFmtId=\"0\" fontId=\"4\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"bottom\" wrapText=\"1\"/></xf>\n")
  append("  </cellXfs>\n")
  append("  <cellStyles count=\"1\">\n")
  append("    <cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/>\n")
  append("  </cellStyles>\n")
  append("</styleSheet>")
}

private class SharedStringsTable {
  private val strings = mutableListOf<String>()
  private val indexMap = LinkedHashMap<String, Int>()
  var totalReferences = 0
    private set

  fun intern(value: String): Int {
    totalReferences++
    return indexMap.getOrPut(value) {
      val idx = strings.size
      strings.add(value)
      idx
    }
  }

  fun buildXml(): String = buildString {
    append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
    append("<sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" count=\"")
    append(totalReferences)
    append("\" uniqueCount=\"")
    append(strings.size)
    append("\">\n")
    strings.forEach { text ->
      append("  <si><t xml:space=\"preserve\">")
      append(escapeXml(text))
      append("</t></si>\n")
    }
    append("</sst>")
  }
}

private class SheetRowsBuilder(
  private val sharedStrings: SharedStringsTable,
  private val colCount: Int,
) {
  private val rows = StringBuilder()
  private val merges = mutableListOf<String>()
  var currentRow = 1
    private set

  fun addBlankRow() {
    rows.append("    <row r=\"").append(currentRow).append("\"/>\n")
    currentRow++
  }

  fun addMergedBannerRow(text: String, style: Int, heightPt: Int? = null) {
    val r = currentRow
    val cells = (0 until colCount).map { idx ->
      SheetCell.Text(if (idx == 0) text else "", style = style)
    }
    addRow(cells, heightPt = heightPt)
    if (colCount > 1) {
      merges.add("A$r:${colLetter(colCount - 1)}$r")
    }
  }

  /**
   * Appends a data row and returns the 1-based Excel row index that was written.
   */
  fun addRow(cells: List<SheetCell>, heightPt: Int? = null): Int {
    val r = currentRow++
    rows.append("    <row r=\"").append(r).append("\"")
    if (heightPt != null) {
      rows.append(" ht=\"").append(heightPt).append("\" customHeight=\"1\"")
    }
    rows.append(">")
    cells.forEachIndexed { colIdx, cell ->
      val ref = "${colLetter(colIdx)}$r"
      when (cell) {
        is SheetCell.Text -> {
          val strIdx = sharedStrings.intern(cell.value)
          rows.append("<c r=\"").append(ref).append("\" t=\"s\" s=\"").append(cell.style)
            .append("\"><v>").append(strIdx).append("</v></c>")
        }
        is SheetCell.Number -> {
          rows.append("<c r=\"").append(ref).append("\" s=\"").append(cell.style).append("\"><v>")
            .append(cell.value)
            .append("</v></c>")
        }
        is SheetCell.FormulaNumber -> {
          rows.append("<c r=\"").append(ref).append("\" s=\"").append(cell.style).append("\"><f>")
            .append(escapeXml(cell.formula))
            .append("</f><v>").append(cell.cachedValue).append("</v></c>")
        }
      }
    }
    rows.append("</row>\n")
    return r
  }

  fun dimensionRef(): String {
    val lastRow = (currentRow - 1).coerceAtLeast(1)
    return "A1:${colLetter(colCount - 1)}$lastRow"
  }

  fun buildRowsXml(): String = rows.toString()

  fun buildMergeCellsXml(): String {
    if (merges.isEmpty()) return ""
    return buildString {
      append("  <mergeCells count=\"").append(merges.size).append("\">\n")
      merges.forEach { ref ->
        append("    <mergeCell ref=\"").append(ref).append("\"/>\n")
      }
      append("  </mergeCells>\n")
    }
  }

  private fun colLetter(index: Int): String {
    var n = index
    val sb = StringBuilder()
    while (n >= 0) {
      sb.append(('A' + (n % 26)))
      n = (n / 26) - 1
    }
    return sb.reverse().toString()
  }
}

private sealed class SheetCell(val style: Int) {
  class Text(val value: String, style: Int = 4) : SheetCell(style)
  class Number(val value: Long, style: Int = 4) : SheetCell(style)
  class FormulaNumber(val formula: String, val cachedValue: Long, style: Int = 5) : SheetCell(style)
}

private fun buildSummaryAndShopsSheetXml(
  snapshot: PackingDashboardSnapshot,
  selectedRouteId: String,
  now: Date,
  sharedStrings: SharedStringsTable,
  routeQrFileName: String?,
  shopQrFileNames: Map<String, String>,
  placementsOut: MutableList<SheetQrPlacement>,
): String {
  val b = SheetRowsBuilder(sharedStrings = sharedStrings, colCount = 6)
  val generatedAt = SimpleDateFormat("dd-MMM-yyyy HH:mm", Locale.US).format(now)
  val routeLabel = when {
    snapshot.selectedRoute != null -> "${snapshot.selectedRoute.name} (${snapshot.selectedRoute.id})"
    selectedRouteId == RoutesCatalog.UNALLOCATED -> "Unassigned Queue"
    else -> "All Active Routes"
  }

  // Title
  b.addMergedBannerRow("HOMELY BY HOMIE — PACKING & DRIVER DISPATCH LIST", style = 1, heightPt = 24)
  b.addMergedBannerRow(
    "Generated: $generatedAt  |  Route: $routeLabel  |  Driver QR codes embedded in Column F for printout navigation",
    style = 6,
    heightPt = 20,
  )
  b.addBlankRow()

  // Section 1: Vehicle Details + Route QR
  b.addMergedBannerRow("VEHICLE DETAILS", style = 2, heightPt = 22)
  val r = snapshot.selectedRoute
  b.addRow(
    listOf(
      SheetCell.Text("Vehicle", style = 5),
      SheetCell.Text(r?.vehicle ?: "Combined Dispatch Fleet", style = 4),
      SheetCell.Text("Driver", style = 5),
      SheetCell.Text(r?.driverName ?: "Fleet Team", style = 4),
      SheetCell.Text(r?.driverPhone.orEmpty(), style = 4),
      SheetCell.Text("Route Nav QR", style = 3),
    ),
    heightPt = 22,
  )
  b.addRow(
    listOf(
      SheetCell.Text("Route", style = 5),
      SheetCell.Text(routeLabel, style = 4),
      SheetCell.Text("Staging Bay", style = 5),
      SheetCell.Text(r?.stagingBay ?: "Central Warehouse Hub", style = 4),
      SheetCell.Text(r?.dispatchWindow ?: "Same-day", style = 4),
      SheetCell.Text(if (routeQrFileName != null) "Scan Full Route ->" else "—", style = 7),
    ),
    heightPt = 22,
  )
  val routeQrRow1Based = b.addRow(
    listOf(
      SheetCell.Text("Total Shops", style = 5),
      SheetCell.Number(snapshot.totalShopsCount.toLong(), style = 4),
      SheetCell.Text("Total Packets", style = 5),
      SheetCell.Number(snapshot.totalOrderedPacks.toLong(), style = 4),
      SheetCell.Text(String.format(Locale.US, "Est. Weight: %.1f kg", snapshot.payloadWeightKg), style = 4),
      SheetCell.Text("", style = 7),
    ),
    heightPt = if (routeQrFileName != null) QR_ROW_HEIGHT_PT else 22,
  )
  if (routeQrFileName != null) {
    placementsOut += SheetQrPlacement(
      mediaEntryName = routeQrFileName,
      colZeroBased = 5,
      rowZeroBased = routeQrRow1Based - 1,
      caption = "Scan QR to navigate full route ($routeLabel)",
    )
  }
  b.addBlankRow()

  // Section 2: Overall Count of Different Packets
  b.addMergedBannerRow("OVERALL PACKET COUNT", style = 2, heightPt = 22)
  if (snapshot.productionBySize.isNotEmpty()) {
    b.addRow(
      listOf(
        SheetCell.Text("Packet Size", style = 3),
        SheetCell.Text("Variant Count", style = 3),
        SheetCell.Text("Total Packets", style = 3),
        SheetCell.Text("Unit", style = 3),
        SheetCell.Text("Loaded (pk)", style = 3),
        SheetCell.Text("Prepare (pk)", style = 3),
      ),
      heightPt = 22,
    )
    snapshot.productionBySize.forEach { target ->
      b.addRow(
        listOf(
          SheetCell.Text("${target.packSize} Packs", style = 4),
          SheetCell.Number(target.skuCount.toLong(), style = 4),
          SheetCell.Number(target.orderedPacks.toLong(), style = 4),
          SheetCell.Text("pk", style = 4),
          SheetCell.Number(target.loadedPacks.toLong(), style = 4),
          SheetCell.Number(target.toPreparePacks.toLong(), style = 4),
        ),
      )
    }
    b.addBlankRow()
  }

  val allPacketLines = snapshot.categoryGroups.flatMap { it.items }
  b.addRow(
    listOf(
      SheetCell.Text("Snack / Packet Name", style = 3),
      SheetCell.Text("Pack Size", style = 3),
      SheetCell.Text("Total Quantity", style = 3),
      SheetCell.Text("SKU Code", style = 3),
      SheetCell.Text("Shop Drops", style = 3),
      SheetCell.Text("Packed Check", style = 3),
    ),
    heightPt = 22,
  )
  if (allPacketLines.isEmpty()) {
    b.addMergedBannerRow("No packets queued for this selection", style = 4)
  } else {
    val firstSkuRow = b.currentRow
    allPacketLines.forEach { sku ->
      b.addRow(
        listOf(
          SheetCell.Text(sku.productName, style = 4),
          SheetCell.Text(sku.packSize, style = 4),
          SheetCell.Number(sku.orderedPacks.toLong(), style = 4),
          SheetCell.Text(sku.productCode, style = 4),
          SheetCell.Number(sku.allocatedDropCount.toLong(), style = 4),
          SheetCell.Text("[  ] Checked", style = 4),
        ),
      )
    }
    val lastSkuRow = b.currentRow - 1
    b.addRow(
      listOf(
        SheetCell.Text("TOTAL PACKETS", style = 5),
        SheetCell.Text("", style = 5),
        SheetCell.FormulaNumber(
          formula = "SUM(C$firstSkuRow:C$lastSkuRow)",
          cachedValue = allPacketLines.sumOf { it.orderedPacks }.toLong(),
          style = 5,
        ),
        SheetCell.Text("pk", style = 5),
        SheetCell.Text("", style = 5),
        SheetCell.Text("", style = 5),
      ),
    )
  }
  b.addBlankRow()

  // Section 3: Shop-by-Shop Order Details + Per-Shop Navigation QR Code
  b.addMergedBannerRow("SHOP ORDER & DRIVER DISPATCH DETAILS (${snapshot.shopSlips.size} SHOPS)", style = 2, heightPt = 22)
  b.addRow(
    listOf(
      SheetCell.Text("Shop / Packet Name", style = 3),
      SheetCell.Text("Phone / Pack Size", style = 3),
      SheetCell.Text("Packets Qty", style = 3),
      SheetCell.Text("Stop, Order # & Address", style = 3),
      SheetCell.Text("Dispatch / Check", style = 3),
      SheetCell.Text("Location QR (Scan)", style = 3),
    ),
    heightPt = 22,
  )
  if (snapshot.shopSlips.isEmpty()) {
    b.addMergedBannerRow("No shop orders in this route filter", style = 4)
  } else {
    snapshot.shopSlips.forEachIndexed { shopIndex, slip ->
      val shopQty = slip.items.sumOf { it.quantity }.takeIf { it > 0 } ?: slip.order.itemCount
      val stopLabel = if (slip.deliveryStopNumber > 0) "Stop #${slip.deliveryStopNumber}" else "Unassigned"
      val statusText = when {
        slip.isPacked -> "Packed"
        slip.isStockPending -> "Stock Hold"
        else -> "Pending"
      }
      b.addRow(
        listOf(
          SheetCell.Text("${shopIndex + 1}. ${slip.order.shopName} (${slip.order.shopCode})", style = 5),
          SheetCell.Text(slip.shop?.phone?.takeIf { it.isNotBlank() } ?: slip.order.shopCode, style = 5),
          SheetCell.Number(shopQty.toLong(), style = 5),
          SheetCell.Text("$stopLabel • ${slip.packageLabel} • ${slip.order.orderCode}", style = 5),
          SheetCell.Text(String.format(Locale.US, "%s • ₹%.0f", statusText, slip.order.totalAmount), style = 5),
          SheetCell.Text("Scan Map QR Below", style = 5),
        ),
        heightPt = 22,
      )

      val ownerText = slip.shop?.ownerName?.takeIf { it.isNotBlank() }?.let { "Owner: $it\n" }.orEmpty()
      val addrText = listOfNotNull(
        slip.shop?.address?.takeIf { it.isNotBlank() },
        slip.shop?.pinCode?.takeIf { it.isNotBlank() }?.let { "PIN $it" },
      ).joinToString(", ").ifBlank { "Address on file" }
      val noteText = buildString {
        if (slip.order.note.isNotBlank()) append("Note: ${slip.order.note}\n")
        append("Packed [  ]  Delivered [  ]")
      }
      val qrRow1Based = b.addRow(
        listOf(
          SheetCell.Text("${ownerText}Addr: $addrText", style = 4),
          SheetCell.Text(slip.shop?.secondaryPhone?.takeIf { it.isNotBlank() }?.let { "Alt: $it" } ?: "Driver Check", style = 4),
          SheetCell.Text("Sign:\n________", style = 4),
          SheetCell.Text(slip.order.note.ifBlank { slip.route?.name ?: "Assigned Stop" }, style = 4),
          SheetCell.Text(noteText, style = 4),
          SheetCell.Text("", style = 7),
        ),
        heightPt = QR_ROW_HEIGHT_PT,
      )
      val qrFile = shopQrFileNames[slip.order.id]
      if (qrFile != null) {
        placementsOut += SheetQrPlacement(
          mediaEntryName = qrFile,
          colZeroBased = 5,
          rowZeroBased = qrRow1Based - 1,
          caption = "Navigate to ${slip.order.shopName} (${slip.order.orderCode})",
        )
      }

      if (slip.items.isNotEmpty()) {
        slip.items.forEachIndexed { idx, line ->
          b.addRow(
            listOf(
              SheetCell.Text("   • ${line.productName}", style = 4),
              SheetCell.Text(line.packSize, style = 4),
              SheetCell.Number(line.quantity.toLong(), style = 4),
              SheetCell.Text(line.productCode, style = 4),
              SheetCell.Text(if (idx == 0) "[  ] Qty OK" else "", style = 4),
              SheetCell.Text("", style = 4),
            ),
          )
        }
      } else {
        b.addRow(
          listOf(
            SheetCell.Text("   • ${slip.order.itemsSummary}", style = 4),
            SheetCell.Text("Standard", style = 4),
            SheetCell.Number(slip.order.itemCount.toLong(), style = 4),
            SheetCell.Text(slip.order.orderCode, style = 4),
            SheetCell.Text("[  ] Qty OK", style = 4),
            SheetCell.Text("", style = 4),
          ),
        )
      }
    }
  }

  return buildString {
    append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
    append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">\n")
    append("  <sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr>\n")
    append("  <dimension ref=\"").append(b.dimensionRef()).append("\"/>\n")
    append("  <sheetViews><sheetView tabSelected=\"1\" workbookViewId=\"0\"/></sheetViews>\n")
    append("  <sheetFormatPr defaultRowHeight=\"16\"/>\n")
    append("  <cols>\n")
    append("    <col min=\"1\" max=\"1\" width=\"32\" customWidth=\"1\"/>\n")
    append("    <col min=\"2\" max=\"2\" width=\"17\" customWidth=\"1\"/>\n")
    append("    <col min=\"3\" max=\"3\" width=\"14\" customWidth=\"1\"/>\n")
    append("    <col min=\"4\" max=\"4\" width=\"26\" customWidth=\"1\"/>\n")
    append("    <col min=\"5\" max=\"5\" width=\"24\" customWidth=\"1\"/>\n")
    append("    <col min=\"6\" max=\"6\" width=\"19\" customWidth=\"1\"/>\n")
    append("  </cols>\n")
    append("  <sheetData>\n")
    append(b.buildRowsXml())
    append("  </sheetData>\n")
    append(b.buildMergeCellsXml())
    append("  <printOptions gridLines=\"1\" gridLinesSet=\"1\"/>\n")
    append("  <pageMargins left=\"0.4\" right=\"0.4\" top=\"0.5\" bottom=\"0.5\" header=\"0.25\" footer=\"0.25\"/>\n")
    append("  <pageSetup orientation=\"portrait\" paperSize=\"9\" fitToWidth=\"1\" fitToHeight=\"0\"/>\n")
    append("  <headerFooter><oddFooter>&amp;CHomely by Homie Dispatch Sheet • Page &amp;P of &amp;N</oddFooter></headerFooter>\n")
    if (placementsOut.isNotEmpty()) {
      append("  <drawing r:id=\"rId1\"/>\n")
    }
    append("</worksheet>")
  }
}

private fun buildDriverDeliverySheetXml(
  snapshot: PackingDashboardSnapshot,
  selectedRouteId: String,
  now: Date,
  sharedStrings: SharedStringsTable,
  routeQrFileName: String?,
  shopQrFileNames: Map<String, String>,
  placementsOut: MutableList<SheetQrPlacement>,
): String {
  val b = SheetRowsBuilder(sharedStrings = sharedStrings, colCount = 8)
  val generatedAt = SimpleDateFormat("dd-MMM-yyyy HH:mm", Locale.US).format(now)
  val r = snapshot.selectedRoute
  val routeLabel = when {
    r != null -> "${r.name} (${r.id})"
    selectedRouteId == RoutesCatalog.UNALLOCATED -> "Unassigned Queue"
    else -> "All Active Routes"
  }
  val driverSummary = buildString {
    append("Vehicle: ").append(r?.vehicle ?: "Combined Dispatch Fleet")
    append("  |  Driver: ").append(r?.driverName ?: "Fleet Team")
    if (!r?.driverPhone.isNullOrBlank()) append(" (").append(r!!.driverPhone).append(")")
    append("  |  Bay: ").append(r?.stagingBay ?: "Central Hub")
    append("  |  Date: ").append(generatedAt)
  }

  b.addMergedBannerRow("HOMELY BY HOMIE — DRIVER DELIVERY MANIFEST & QR NAVIGATION SHEET", style = 1, heightPt = 24)
  b.addMergedBannerRow(driverSummary, style = 6, heightPt = 20)

  val driverSlips = sortSlipsForDriverDelivery(snapshot.shopSlips)
  if (routeQrFileName != null) {
    val stopCorridor = driverSlips.joinToString(" -> ") { slip ->
      val stopTag = if (slip.deliveryStopNumber > 0) "#${slip.deliveryStopNumber}" else slip.packageLabel
      "$stopTag ${slip.order.shopName}"
    }.ifBlank { routeLabel }
    val headerQrRow = b.addRow(
      listOf(
        SheetCell.Text("Route", style = 5),
        SheetCell.Text(routeLabel, style = 5),
        SheetCell.Text("Delivery Stops (${driverSlips.size}):\n$stopCorridor", style = 4),
        SheetCell.Text("Total Packets: ${snapshot.totalOrderedPacks} pk\nEst. Weight: ${String.format(Locale.US, "%.1f kg", snapshot.payloadWeightKg)}", style = 4),
        SheetCell.Text(r?.dispatchWindow ?: "Same-day", style = 4),
        SheetCell.Number(snapshot.totalOrderedPacks.toLong(), style = 5),
        SheetCell.Text("Scan Col H QR\nfor Full Route", style = 5),
        SheetCell.Text("", style = 7),
      ),
      heightPt = QR_ROW_HEIGHT_PT,
    )
    placementsOut += SheetQrPlacement(
      mediaEntryName = routeQrFileName,
      colZeroBased = 7,
      rowZeroBased = headerQrRow - 1,
      caption = "Full Route Driving Navigation ($routeLabel)",
    )
  }
  b.addBlankRow()

  b.addRow(
    listOf(
      SheetCell.Text("Stop #", style = 3),
      SheetCell.Text("Shop & Code", style = 3),
      SheetCell.Text("Phone & Delivery Address", style = 3),
      SheetCell.Text("Order # & Packet Item", style = 3),
      SheetCell.Text("Size", style = 3),
      SheetCell.Text("Qty (pk)", style = 3),
      SheetCell.Text("Collect (₹) & Sign", style = 3),
      SheetCell.Text("Scan QR to Navigate", style = 3),
    ),
    heightPt = 24,
  )

  driverSlips.forEach { slip ->
    val stopNum = if (slip.deliveryStopNumber > 0) slip.deliveryStopNumber.toLong() else slip.packOrderNumber.toLong()
    val shopAndOwner = buildString {
      append(slip.order.shopName).append(" (").append(slip.order.shopCode).append(")")
      if (!slip.shop?.ownerName.isNullOrBlank()) append("\nOwner: ").append(slip.shop!!.ownerName)
      append("\n").append(slip.packageLabel)
    }
    val phoneAndAddress = buildString {
      if (!slip.shop?.phone.isNullOrBlank()) append("Ph: ").append(slip.shop!!.phone).append("\n")
      if (!slip.shop?.address.isNullOrBlank()) append(slip.shop!!.address)
      if (!slip.shop?.pinCode.isNullOrBlank()) append(" - ").append(slip.shop!!.pinCode)
      if (isBlank()) append(slip.route?.name ?: "Address on file")
    }
    val collectAndCheck = String.format(
      Locale.US,
      "₹%.0f (%s)\nDelivered [  ]\nSign: _______",
      slip.order.totalAmount,
      if (slip.isPacked) "Packed" else "Pending",
    )

    val qrFile = shopQrFileNames[slip.order.id]
    if (slip.items.isNotEmpty()) {
      slip.items.forEachIndexed { idx, line ->
        val isFirst = idx == 0
        val rowNum = b.addRow(
          listOf(
            if (isFirst) SheetCell.Number(stopNum, style = 5) else SheetCell.Text("", style = 4),
            SheetCell.Text(if (isFirst) shopAndOwner else "", style = if (isFirst) 5 else 4),
            SheetCell.Text(if (isFirst) phoneAndAddress else slip.order.note.takeIf { idx == 1 }.orEmpty(), style = 4),
            SheetCell.Text(
              if (isFirst) "${slip.order.orderCode} • ${line.productName}" else "   • ${line.productName}",
              style = if (isFirst) 5 else 4,
            ),
            SheetCell.Text(line.packSize, style = 4),
            SheetCell.Number(line.quantity.toLong(), style = 4),
            SheetCell.Text(if (isFirst) collectAndCheck else "", style = 4),
            SheetCell.Text("", style = if (isFirst) 7 else 4),
          ),
          heightPt = if (isFirst && qrFile != null) QR_ROW_HEIGHT_PT else 20,
        )
        if (isFirst && qrFile != null) {
          placementsOut += SheetQrPlacement(
            mediaEntryName = qrFile,
            colZeroBased = 7,
            rowZeroBased = rowNum - 1,
            caption = "Stop #$stopNum — Navigate to ${slip.order.shopName}",
          )
        }
      }
    } else {
      val rowNum = b.addRow(
        listOf(
          SheetCell.Number(stopNum, style = 5),
          SheetCell.Text(shopAndOwner, style = 5),
          SheetCell.Text(phoneAndAddress, style = 4),
          SheetCell.Text("${slip.order.orderCode} • ${slip.order.itemsSummary}", style = 5),
          SheetCell.Text("Standard", style = 4),
          SheetCell.Number(slip.order.itemCount.toLong(), style = 4),
          SheetCell.Text(collectAndCheck, style = 4),
          SheetCell.Text("", style = 7),
        ),
        heightPt = if (qrFile != null) QR_ROW_HEIGHT_PT else 22,
      )
      if (qrFile != null) {
        placementsOut += SheetQrPlacement(
          mediaEntryName = qrFile,
          colZeroBased = 7,
          rowZeroBased = rowNum - 1,
          caption = "Stop #$stopNum — Navigate to ${slip.order.shopName}",
        )
      }
    }
  }

  return buildString {
    append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
    append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">\n")
    append("  <sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr>\n")
    append("  <dimension ref=\"").append(b.dimensionRef()).append("\"/>\n")
    append("  <sheetViews><sheetView workbookViewId=\"0\"/></sheetViews>\n")
    append("  <sheetFormatPr defaultRowHeight=\"16\"/>\n")
    append("  <cols>\n")
    append("    <col min=\"1\" max=\"1\" width=\"8\" customWidth=\"1\"/>\n")
    append("    <col min=\"2\" max=\"2\" width=\"26\" customWidth=\"1\"/>\n")
    append("    <col min=\"3\" max=\"3\" width=\"28\" customWidth=\"1\"/>\n")
    append("    <col min=\"4\" max=\"4\" width=\"26\" customWidth=\"1\"/>\n")
    append("    <col min=\"5\" max=\"5\" width=\"9\" customWidth=\"1\"/>\n")
    append("    <col min=\"6\" max=\"6\" width=\"10\" customWidth=\"1\"/>\n")
    append("    <col min=\"7\" max=\"7\" width=\"19\" customWidth=\"1\"/>\n")
    append("    <col min=\"8\" max=\"8\" width=\"19\" customWidth=\"1\"/>\n")
    append("  </cols>\n")
    append("  <sheetData>\n")
    append(b.buildRowsXml())
    append("  </sheetData>\n")
    append(b.buildMergeCellsXml())
    append("  <printOptions gridLines=\"1\" gridLinesSet=\"1\"/>\n")
    append("  <pageMargins left=\"0.35\" right=\"0.35\" top=\"0.45\" bottom=\"0.45\" header=\"0.2\" footer=\"0.2\"/>\n")
    append("  <pageSetup orientation=\"landscape\" paperSize=\"9\" fitToWidth=\"1\" fitToHeight=\"0\"/>\n")
    append("  <headerFooter><oddFooter>&amp;CHomely by Homie Driver Delivery Manifest • Scan QR to Navigate • Page &amp;P of &amp;N</oddFooter></headerFooter>\n")
    if (placementsOut.isNotEmpty()) {
      append("  <drawing r:id=\"rId1\"/>\n")
    }
    append("</worksheet>")
  }
}

private fun escapeXml(input: String): String {
  if (input.isEmpty()) return ""
  val sb = StringBuilder(input.length)
  for (ch in input) {
    when (ch) {
      '&' -> sb.append("&amp;")
      '<' -> sb.append("&lt;")
      '>' -> sb.append("&gt;")
      '"' -> sb.append("&quot;")
      '\'' -> sb.append("&apos;")
      else -> if (ch >= ' ' || ch == '\t' || ch == '\n' || ch == '\r') sb.append(ch)
    }
  }
  return sb.toString()
}
