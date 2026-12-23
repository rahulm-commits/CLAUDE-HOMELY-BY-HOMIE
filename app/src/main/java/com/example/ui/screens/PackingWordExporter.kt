package com.example.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import android.util.Base64
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.FileProvider
import com.example.data.model.RoutesCatalog
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

const val DOCX_MIME_TYPE =
  "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

private const val WORD_QR_EMU_SIZE = 914400L // 1.0 inch square QR code on printed shop slip

fun buildPackingWordFileName(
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
  return "Homely_Shop_Package_Slips_${routeSlug}_$dateTag.docx"
}

/**
 * Builds a standards-compliant Office Open XML (.docx) Word document containing one full
 * printable page per shop package, complete with delivery header (shop name, owner, contact
 * phone, address, PIN), route/order badge, embedded location QR code, and itemized snack table
 * ready to print and stick on top of each packed bag/package.
 */
fun buildPackingWordBytes(
  snapshot: PackingDashboardSnapshot,
  selectedRouteId: String,
  now: Date = Date(),
): ByteArray {
  val generatedAt = SimpleDateFormat("dd-MMM-yyyy HH:mm", Locale.US).format(now)
  val mediaEntries = LinkedHashMap<String, ByteArray>()
  val relsList = mutableListOf<WordImageRel>()

  val slips = snapshot.shopSlips
  slips.forEachIndexed { idx, slip ->
    val stopTag = if (slip.deliveryStopNumber > 0) slip.deliveryStopNumber else idx + 1
    val safeOrderKey = slip.order.id.replace(Regex("""[^A-Za-z0-9_-]"""), "_").take(24)
    val fileName = "qr_shop_${idx + 1}_stop${stopTag}_$safeOrderKey.png"
    mediaEntries[fileName] = generateQrCodePngBytes(buildShopNavigationUrl(slip))
    relsList += WordImageRel(
      orderId = slip.order.id,
      relId = "rId${idx + 2}", // rId1 reserved for styles.xml
      fileName = fileName,
      docPrId = idx + 1,
    )
  }

  val documentXml = buildWordDocumentXml(
    snapshot = snapshot,
    selectedRouteId = selectedRouteId,
    generatedAt = generatedAt,
    imageRelsByOrderId = relsList.associateBy { it.orderId },
  )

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

    putXml("[Content_Types].xml", buildWordContentTypesXml())
    putXml("_rels/.rels", buildWordRootRelsXml())
    putXml("word/_rels/document.xml.rels", buildWordDocumentRelsXml(relsList))
    putXml("word/styles.xml", buildWordStylesXml())
    putXml("word/document.xml", documentXml)

    mediaEntries.forEach { (fileName, pngBytes) ->
      putBytes("word/media/$fileName", pngBytes)
    }
  }
  return out.toByteArray()
}

fun writePackingWordToCache(
  context: Context,
  snapshot: PackingDashboardSnapshot,
  selectedRouteId: String,
  now: Date = Date(),
): Pair<File, Uri> {
  val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
  val file = File(exportDir, buildPackingWordFileName(snapshot, selectedRouteId, now))
  file.writeBytes(buildPackingWordBytes(snapshot, selectedRouteId, now))
  val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
  return file to uri
}

fun exportPackingWord(
  context: Context,
  snapshot: PackingDashboardSnapshot,
  selectedRouteId: String,
  preferOpenViewer: Boolean,
): Result<File> = runCatching {
  val (file, uri) = writePackingWordToCache(context, snapshot, selectedRouteId)
  val title = "Homely Shop Package Slips (.docx)"

  if (preferOpenViewer) {
    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, DOCX_MIME_TYPE)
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
    type = DOCX_MIME_TYPE
    putExtra(Intent.EXTRA_STREAM, uri)
    putExtra(Intent.EXTRA_SUBJECT, title)
    putExtra(
      Intent.EXTRA_TEXT,
      "Homely by Homie Separate Shop Package Labels (${snapshot.shopSlips.size} shops) — print 1 page per bag.",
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

/**
 * Generates printable A4 HTML where each shop's delivery header and product list occupies its own
 * dedicated physical page (`break-after: page`) so it can be printed straight on a network printer
 * and stuck onto the corresponding packed bag/package.
 */
fun buildShopPackageLabelsPrintHtml(
  snapshot: PackingDashboardSnapshot,
  selectedRouteId: String,
  now: Date = Date(),
): String {
  val generatedAt = SimpleDateFormat("dd-MMM-yyyy HH:mm", Locale.US).format(now)
  val slips = snapshot.shopSlips
  val routeFallbackName = when {
    snapshot.selectedRoute != null -> "${snapshot.selectedRoute.name} (${snapshot.selectedRoute.id})"
    selectedRouteId == RoutesCatalog.UNALLOCATED -> "Unassigned Queue"
    else -> "All Active Routes"
  }

  return buildString {
    append("<!DOCTYPE html><html><head><meta charset=\"UTF-8\"/>")
    append("<title>Homely Shop Package Slips</title>")
    append("<style>")
    append("@page { size: A4 portrait; margin: 10mm; }")
    append("* { box-sizing: border-box; font-family: -apple-system, 'Segoe UI', Roboto, Arial, sans-serif; }")
    append("body { margin: 0; color: #111827; background: #FFFFFF; }")
    append(".shop-slip-page { page-break-after: always; break-after: page; padding: 6px 2px; border: 2px solid #1B5E20; border-radius: 8px; padding: 14px; }")
    append(".shop-slip-page:last-child { page-break-after: auto; break-after: auto; }")
    append(".banner { display: flex; justify-content: space-between; align-items: center; background: #1B5E20; color: #FFFFFF; padding: 10px 14px; border-radius: 6px; margin-bottom: 12px; }")
    append(".banner-left .brand { font-size: 11px; letter-spacing: 0.8px; opacity: 0.9; font-weight: 700; }")
    append(".banner-left .shop { font-size: 20px; font-weight: 800; margin-top: 2px; }")
    append(".banner-right { text-align: right; }")
    append(".banner-right .pkg { font-size: 18px; font-weight: 800; }")
    append(".banner-right .ord { font-size: 12px; opacity: 0.95; margin-top: 2px; }")
    append(".header-grid { display: flex; gap: 12px; border: 1.5px solid #D1D5DB; border-radius: 6px; padding: 10px 12px; background: #F9FAFB; margin-bottom: 14px; align-items: center; }")
    append(".header-info { flex: 1; font-size: 13px; line-height: 1.55; }")
    append(".header-info .row-line strong { color: #1B5E20; min-width: 110px; display: inline-block; }")
    append(".qr-box { width: 120px; text-align: center; border-left: 1px solid #E5E7EB; padding-left: 10px; }")
    append(".qr-box img { width: 98px; height: 98px; display: block; margin: 0 auto 4px auto; }")
    append(".qr-box .qr-caption { font-size: 10px; font-weight: 700; color: #374151; }")
    append("table.items { width: 100%; border-collapse: collapse; margin-bottom: 14px; font-size: 13px; }")
    append("table.items th { background: #E8F5E9; color: #1B5E20; text-align: left; padding: 8px 10px; border: 1px solid #C8E6C9; font-weight: 700; }")
    append("table.items td { padding: 7px 10px; border: 1px solid #D1D5DB; }")
    append("table.items tr.total td { background: #F1F8E9; font-weight: 800; color: #1B5E20; }")
    append(".qty { text-align: right; font-weight: 700; }")
    append(".chk { text-align: center; width: 70px; font-family: monospace; font-size: 14px; }")
    append(".sticker-footer { border: 1.5px dashed #1B5E20; background: #F1F8E9; padding: 10px 12px; border-radius: 6px; font-size: 12px; display: flex; justify-content: space-between; align-items: center; }")
    append(".sticker-footer .tag { font-weight: 800; color: #1B5E20; text-transform: uppercase; }")
    append("</style></head><body>")

    if (slips.isEmpty()) {
      append("<div class=\"shop-slip-page\"><h2>No Shop Orders Queued</h2><p>Route: ")
      append(escapeHtml(routeFallbackName)).append(" • ").append(escapeHtml(generatedAt))
      append("</p></div>")
    } else {
      slips.forEachIndexed { idx, slip ->
        val stopLabel = if (slip.deliveryStopNumber > 0) "STOP #${slip.deliveryStopNumber}" else "UNASSIGNED"
        val owner = slip.shop?.ownerName?.takeIf { it.isNotBlank() } ?: "Shop Counter"
        val phone = buildString {
          val primary = slip.shop?.phone?.trim().orEmpty()
          val secondary = slip.shop?.secondaryPhone?.trim().orEmpty()
          append(primary.ifBlank { "On file" })
          if (secondary.isNotBlank()) append(" / Alt: $secondary")
        }
        val address = listOfNotNull(
          slip.shop?.address?.takeIf { it.isNotBlank() },
          slip.shop?.pinCode?.takeIf { it.isNotBlank() }?.let { "PIN: $it" },
        ).joinToString(", ").ifBlank { "Address on file" }
        val routeName = slip.route?.name ?: routeFallbackName
        val vehicleInfo = slip.route?.vehicle ?: snapshot.selectedRoute?.vehicle ?: "Dispatch Fleet"
        val driverInfo = slip.route?.driverName?.let { d ->
          val dp = slip.route.driverPhone
          if (dp.isNotBlank()) "$d ($dp)" else d
        } ?: "Fleet Driver"
        val totalUnits = slip.items.sumOf { it.quantity }.takeIf { it > 0 } ?: slip.order.itemCount
        val qrBase64 = Base64.encodeToString(generateQrCodePngBytes(buildShopNavigationUrl(slip)), Base64.NO_WRAP)

        append("<div class=\"shop-slip-page\">")
        append("<div class=\"banner\">")
        append("<div class=\"banner-left\">")
        append("<div class=\"brand\">HOMELY BY HOMIE • PACKAGE LABEL (${idx + 1} OF ${slips.size})</div>")
        append("<div class=\"shop\">").append(escapeHtml(slip.order.shopName))
          .append(" (").append(escapeHtml(slip.order.shopCode)).append(")</div>")
        append("</div>")
        append("<div class=\"banner-right\">")
        append("<div class=\"pkg\">").append(escapeHtml(slip.packageLabel.uppercase()))
          .append(" • ").append(escapeHtml(stopLabel)).append("</div>")
        append("<div class=\"ord\">Order: ").append(escapeHtml(slip.order.orderCode))
          .append(" • ").append(escapeHtml(generatedAt)).append("</div>")
        append("</div></div>")

        append("<div class=\"header-grid\">")
        append("<div class=\"header-info\">")
        append("<div class=\"row-line\"><strong>Shop Name:</strong> ").append(escapeHtml(slip.order.shopName))
          .append(" (").append(escapeHtml(slip.order.shopCode)).append(")</div>")
        append("<div class=\"row-line\"><strong>Contact:</strong> ").append(escapeHtml(owner))
          .append(" • ").append(escapeHtml(phone)).append("</div>")
        append("<div class=\"row-line\"><strong>Address:</strong> ").append(escapeHtml(address)).append("</div>")
        append("<div class=\"row-line\"><strong>Route / Van:</strong> ").append(escapeHtml(routeName))
          .append(" • ").append(escapeHtml(vehicleInfo)).append("</div>")
        append("<div class=\"row-line\"><strong>Driver:</strong> ").append(escapeHtml(driverInfo))
          .append(" • <strong>Amount:</strong> ").append(String.format(Locale.US, "₹%.0f", slip.order.totalAmount)).append("</div>")
        if (slip.order.note.isNotBlank()) {
          append("<div class=\"row-line\"><strong>Note:</strong> ").append(escapeHtml(slip.order.note)).append("</div>")
        }
        append("</div>")
        append("<div class=\"qr-box\">")
        append("<img src=\"data:image/png;base64,").append(qrBase64).append("\" alt=\"Location QR\"/>")
        append("<div class=\"qr-caption\">Scan QR for Map</div>")
        append("</div></div>")

        append("<table class=\"items\"><thead><tr>")
        append("<th style=\"width:36px\">#</th>")
        append("<th>Snack / Product Name</th>")
        append("<th style=\"width:80px\">Size</th>")
        append("<th style=\"width:80px\">SKU</th>")
        append("<th style=\"width:80px;text-align:right\">Qty (pk)</th>")
        append("<th style=\"width:72px;text-align:center\">Packed</th>")
        append("</tr></thead><tbody>")

        if (slip.items.isNotEmpty()) {
          slip.items.forEachIndexed { itemIdx, line ->
            append("<tr>")
            append("<td>").append(itemIdx + 1).append("</td>")
            append("<td><strong>").append(escapeHtml(line.productName)).append("</strong></td>")
            append("<td>").append(escapeHtml(line.packSize)).append("</td>")
            append("<td>").append(escapeHtml(line.productCode)).append("</td>")
            append("<td class=\"qty\">").append(line.quantity).append("</td>")
            append("<td class=\"chk\">[ &nbsp; ]</td>")
            append("</tr>")
          }
        } else {
          append("<tr>")
          append("<td>1</td>")
          append("<td><strong>").append(escapeHtml(slip.order.itemsSummary)).append("</strong></td>")
          append("<td>Standard</td>")
          append("<td>").append(escapeHtml(slip.order.orderCode)).append("</td>")
          append("<td class=\"qty\">").append(slip.order.itemCount).append("</td>")
          append("<td class=\"chk\">[ &nbsp; ]</td>")
          append("</tr>")
        }

        append("<tr class=\"total\">")
        append("<td colspan=\"4\">TOTAL PACKETS IN PACKAGE</td>")
        append("<td class=\"qty\">").append(totalUnits).append(" pk</td>")
        append("<td class=\"chk\">[ &nbsp; ] ALL</td>")
        append("</tr></tbody></table>")

        append("<div class=\"sticker-footer\">")
        append("<span class=\"tag\">Stick On Top Of Bag / Package — ").append(escapeHtml(slip.packageLabel)).append("</span>")
        append("<span>Packed By: _______________ &nbsp;&nbsp; Checked By: _______________</span>")
        append("</div>")
        append("</div>")
      }
    }
    append("</body></html>")
  }
}

/**
 * Generates a single-sheet printable Driver Delivery Manifest with full route and per-stop QR
 * navigation codes for printing straight on a network printer alongside the per-shop labels.
 */
fun buildDriverManifestPrintHtml(
  snapshot: PackingDashboardSnapshot,
  selectedRouteId: String,
  now: Date = Date(),
): String {
  val generatedAt = SimpleDateFormat("dd-MMM-yyyy HH:mm", Locale.US).format(now)
  val route = snapshot.selectedRoute
  val routeLabel = when {
    route != null -> "${route.name} (${route.id})"
    selectedRouteId == RoutesCatalog.UNALLOCATED -> "Unassigned Queue"
    else -> "All Active Routes"
  }
  val routeUrl = buildRouteNavigationUrl(snapshot.shopSlips)
  val routeQrBase64 = routeUrl?.let {
    Base64.encodeToString(generateQrCodePngBytes(it), Base64.NO_WRAP)
  }
  val driverSlips = snapshot.shopSlips.sortedWith(
    compareBy<ShopPackingSlip>(
      { if (it.deliveryStopNumber > 0) 0 else 1 },
      { if (it.deliveryStopNumber > 0) it.deliveryStopNumber else it.packOrderNumber },
      { it.packOrderNumber },
    ),
  )

  return buildString {
    append("<!DOCTYPE html><html><head><meta charset=\"UTF-8\"/>")
    append("<title>Homely Driver Delivery Manifest</title>")
    append("<style>")
    append("@page { size: A4 landscape; margin: 10mm; }")
    append("* { box-sizing: border-box; font-family: -apple-system, 'Segoe UI', Roboto, Arial, sans-serif; }")
    append("body { margin: 0; color: #111827; }")
    append(".head { display: flex; justify-content: space-between; align-items: center; background: #1B5E20; color: #FFFFFF; padding: 10px 14px; border-radius: 6px; margin-bottom: 10px; }")
    append(".meta { display: flex; justify-content: space-between; border: 1px solid #D1D5DB; padding: 8px 12px; border-radius: 6px; margin-bottom: 10px; background: #F9FAFB; font-size: 12px; align-items: center; }")
    append("table { width: 100%; border-collapse: collapse; font-size: 12px; }")
    append("th { background: #E8F5E9; color: #1B5E20; border: 1px solid #C8E6C9; padding: 6px 8px; text-align: left; }")
    append("td { border: 1px solid #D1D5DB; padding: 6px 8px; vertical-align: middle; }")
    append(".qr { width: 72px; height: 72px; display: block; margin: 0 auto; }")
    append("</style></head><body>")
    append("<div class=\"head\">")
    append("<div><div style=\"font-size:11px;opacity:0.9\">HOMELY BY HOMIE</div><div style=\"font-size:18px;font-weight:800\">DRIVER DELIVERY MANIFEST &amp; QR ROUTE SHEET</div></div>")
    append("<div style=\"text-align:right;font-size:12px\"><div>").append(escapeHtml(routeLabel)).append("</div><div>")
      .append(escapeHtml(generatedAt)).append("</div></div>")
    append("</div>")

    append("<div class=\"meta\"><div>")
    append("<strong>Vehicle:</strong> ").append(escapeHtml(route?.vehicle ?: "Combined Dispatch Fleet"))
      .append(" &nbsp;|&nbsp; <strong>Driver:</strong> ").append(escapeHtml(route?.driverName ?: "Fleet Team"))
    if (!route?.driverPhone.isNullOrBlank()) {
      append(" (").append(escapeHtml(route!!.driverPhone)).append(")")
    }
    append("<br/><strong>Staging Bay:</strong> ").append(escapeHtml(route?.stagingBay ?: "Central Hub"))
      .append(" &nbsp;|&nbsp; <strong>Stops:</strong> ").append(driverSlips.size)
      .append(" &nbsp;|&nbsp; <strong>Total Packets:</strong> ").append(snapshot.totalOrderedPacks).append(" pk")
    append("</div>")
    if (routeQrBase64 != null) {
      append("<div style=\"text-align:center\"><img style=\"width:76px;height:76px\" src=\"data:image/png;base64,")
        .append(routeQrBase64).append("\"/><div style=\"font-size:10px;font-weight:700\">Full Route QR</div></div>")
    }
    append("</div>")

    append("<table><thead><tr>")
    append("<th style=\"width:52px\">Stop #</th>")
    append("<th>Shop &amp; Pkg Label</th>")
    append("<th>Contact &amp; Address</th>")
    append("<th>Order &amp; Items</th>")
    append("<th style=\"width:62px\">Qty</th>")
    append("<th style=\"width:110px\">Collect / Sign</th>")
    append("<th style=\"width:86px;text-align:center\">Map QR</th>")
    append("</tr></thead><tbody>")

    driverSlips.forEach { slip ->
      val stopNum = if (slip.deliveryStopNumber > 0) slip.deliveryStopNumber else slip.packOrderNumber
      val phone = slip.shop?.phone?.takeIf { it.isNotBlank() } ?: "On file"
      val addr = listOfNotNull(
        slip.shop?.address?.takeIf { it.isNotBlank() },
        slip.shop?.pinCode?.takeIf { it.isNotBlank() },
      ).joinToString(", ").ifBlank { "Address on file" }
      val totalQty = slip.items.sumOf { it.quantity }.takeIf { it > 0 } ?: slip.order.itemCount
      val itemsText = if (slip.items.isNotEmpty()) {
        slip.items.joinToString(", ") { "${it.productName} (${it.packSize}) x${it.quantity}" }
      } else {
        slip.order.itemsSummary
      }
      val shopQr = Base64.encodeToString(generateQrCodePngBytes(buildShopNavigationUrl(slip)), Base64.NO_WRAP)

      append("<tr>")
      append("<td style=\"font-weight:800;text-align:center\">#").append(stopNum).append("</td>")
      append("<td><strong>").append(escapeHtml(slip.order.shopName)).append("</strong><br/>")
        .append(escapeHtml(slip.packageLabel)).append(" • ").append(escapeHtml(slip.order.shopCode)).append("</td>")
      append("<td>Ph: ").append(escapeHtml(phone)).append("<br/>").append(escapeHtml(addr)).append("</td>")
      append("<td><strong>").append(escapeHtml(slip.order.orderCode)).append("</strong><br/>")
        .append(escapeHtml(itemsText)).append("</td>")
      append("<td style=\"font-weight:800;text-align:right\">").append(totalQty).append(" pk</td>")
      append("<td>").append(String.format(Locale.US, "₹%.0f", slip.order.totalAmount))
        .append("<br/>Deliv [ ]<br/>Sign: _____</td>")
      append("<td><img class=\"qr\" src=\"data:image/png;base64,").append(shopQr).append("\"/></td>")
      append("</tr>")
    }
    append("</tbody></table></body></html>")
  }
}

/**
 * Sends a print-ready HTML document straight to the Android PrintManager system spooler
 * so any connected Wi-Fi / LAN network printer can print the sheets immediately.
 */
fun printHtmlViaAndroidPrintManager(
  context: Context,
  jobName: String,
  htmlContent: String,
  landscape: Boolean = false,
): Result<Unit> = runCatching {
  val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
    ?: error("Android Print Service unavailable on this device")

  val webView = WebView(context)
  webView.settings.javaScriptEnabled = false
  webView.webViewClient = object : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

    override fun onPageFinished(view: WebView?, url: String?) {
      if (view == null) return
      val adapter = view.createPrintDocumentAdapter(jobName)
      val mediaSize = if (landscape) {
        PrintAttributes.MediaSize.ISO_A4.asLandscape()
      } else {
        PrintAttributes.MediaSize.ISO_A4
      }
      printManager.print(
        jobName,
        adapter,
        PrintAttributes.Builder()
          .setMediaSize(mediaSize)
          .build(),
      )
    }
  }
  webView.loadDataWithBaseURL(null, htmlContent, "text/html", "UTF-8", null)
}

private data class WordImageRel(
  val orderId: String,
  val relId: String,
  val fileName: String,
  val docPrId: Int,
)

private fun buildWordContentTypesXml(): String = buildString {
  append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
  append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">\n")
  append("  <Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>\n")
  append("  <Default Extension=\"xml\" ContentType=\"application/xml\"/>\n")
  append("  <Default Extension=\"png\" ContentType=\"image/png\"/>\n")
  append("  <Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>\n")
  append("  <Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>\n")
  append("</Types>")
}

private fun buildWordRootRelsXml(): String = buildString {
  append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
  append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n")
  append("  <Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>\n")
  append("</Relationships>")
}

private fun buildWordDocumentRelsXml(images: List<WordImageRel>): String = buildString {
  append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
  append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n")
  append("  <Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>\n")
  images.forEach { img ->
    append("  <Relationship Id=\"").append(img.relId)
      .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/")
      .append(escapeXmlText(img.fileName)).append("\"/>\n")
  }
  append("</Relationships>")
}

private fun buildWordStylesXml(): String = buildString {
  append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
  append("<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">\n")
  append("  <w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\"/><w:sz w:val=\"22\"/></w:rPr></w:rPrDefault></w:docDefaults>\n")
  append("  <w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style>\n")
  append("</w:styles>")
}

private fun buildWordDocumentXml(
  snapshot: PackingDashboardSnapshot,
  selectedRouteId: String,
  generatedAt: String,
  imageRelsByOrderId: Map<String, WordImageRel>,
): String = buildString {
  val routeFallback = when {
    snapshot.selectedRoute != null -> "${snapshot.selectedRoute.name} (${snapshot.selectedRoute.id})"
    selectedRouteId == RoutesCatalog.UNALLOCATED -> "Unassigned Queue"
    else -> "All Active Routes"
  }

  append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
  append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"")
  append(" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"")
  append(" xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\"")
  append(" xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\"")
  append(" xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">\n")
  append("  <w:body>\n")

  val slips = snapshot.shopSlips
  if (slips.isEmpty()) {
    appendWordParagraph(this, "HOMELY BY HOMIE — SHOP PACKAGE SLIPS", bold = true, sizeHalfPt = 28, colorHex = "1B5E20")
    appendWordParagraph(this, "No shop orders queued for $routeFallback ($generatedAt).", sizeHalfPt = 22, colorHex = "4B5563")
  } else {
    slips.forEachIndexed { idx, slip ->
      if (idx > 0) {
        append("    <w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>\n")
      }

      val stopLabel = if (slip.deliveryStopNumber > 0) "STOP #${slip.deliveryStopNumber}" else "UNASSIGNED"
      val ownerName = slip.shop?.ownerName?.takeIf { it.isNotBlank() } ?: "Shop Counter"
      val contactPhone = buildString {
        val p1 = slip.shop?.phone?.trim().orEmpty()
        val p2 = slip.shop?.secondaryPhone?.trim().orEmpty()
        append(p1.ifBlank { "On file" })
        if (p2.isNotBlank()) append(" / Alt: $p2")
      }
      val fullAddress = listOfNotNull(
        slip.shop?.address?.takeIf { it.isNotBlank() },
        slip.shop?.pinCode?.takeIf { it.isNotBlank() }?.let { "PIN $it" },
      ).joinToString(", ").ifBlank { "Address on file" }
      val routeName = slip.route?.name ?: routeFallback
      val vehicleInfo = slip.route?.vehicle ?: snapshot.selectedRoute?.vehicle ?: "Dispatch Fleet"
      val driverInfo = slip.route?.driverName?.let { d ->
        val dp = slip.route.driverPhone
        if (dp.isNotBlank()) "$d ($dp)" else d
      } ?: "Fleet Driver"
      val totalQty = slip.items.sumOf { it.quantity }.takeIf { it > 0 } ?: slip.order.itemCount

      // 1. Dark green package label top banner table (2 columns: Shop Info | Package & Stop Badge)
      append("    <w:tbl>\n")
      appendTablePr(this, widthDxa = 10320, borderColor = "1B5E20")
      append("      <w:tblGrid><w:gridCol w:w=\"6800\"/><w:gridCol w:w=\"3520\"/></w:tblGrid>\n")
      append("      <w:tr>\n")
      appendWordCellStart(this, widthDxa = 6800, fillHex = "1B5E20")
      appendWordParagraph(this, "HOMELY BY HOMIE • PACKAGE LABEL (${idx + 1} OF ${slips.size})", bold = true, sizeHalfPt = 18, colorHex = "E8F5E9", spacingAfter = 40)
      appendWordParagraph(this, "${slip.order.shopName} (${slip.order.shopCode})", bold = true, sizeHalfPt = 32, colorHex = "FFFFFF", spacingAfter = 20)
      append("        </w:tc>\n")
      appendWordCellStart(this, widthDxa = 3520, fillHex = "1B5E20")
      appendWordParagraph(this, "${slip.packageLabel.uppercase()} • $stopLabel", bold = true, sizeHalfPt = 26, colorHex = "FFFFFF", alignRight = true, spacingAfter = 40)
      appendWordParagraph(this, "Order: ${slip.order.orderCode} • $generatedAt", bold = false, sizeHalfPt = 18, colorHex = "E8F5E9", alignRight = true, spacingAfter = 20)
      append("        </w:tc>\n")
      append("      </w:tr>\n")
      append("    </w:tbl>\n")
      append("    <w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"100\"/></w:pPr></w:p>\n")

      // 2. Delivery Header Details + Scannable QR Code Table
      append("    <w:tbl>\n")
      appendTablePr(this, widthDxa = 10320, borderColor = "D1D5DB")
      append("      <w:tblGrid><w:gridCol w:w=\"7820\"/><w:gridCol w:w=\"2500\"/></w:tblGrid>\n")
      append("      <w:tr>\n")
      appendWordCellStart(this, widthDxa = 7820, fillHex = "F9FAFB")
      appendWordLabelValueParagraph(this, "Shop / Receiver: ", "${slip.order.shopName} (${slip.order.shopCode})")
      appendWordLabelValueParagraph(this, "Contact Person: ", ownerName)
      appendWordLabelValueParagraph(this, "Contact Number: ", contactPhone)
      appendWordLabelValueParagraph(this, "Delivery Address: ", fullAddress)
      appendWordLabelValueParagraph(this, "Route & Vehicle: ", "$routeName • $vehicleInfo")
      appendWordLabelValueParagraph(
        this,
        "Driver & Amount: ",
        String.format(Locale.US, "%s • ₹%.0f (%d pk)", driverInfo, slip.order.totalAmount, totalQty),
      )
      if (slip.order.note.isNotBlank()) {
        appendWordLabelValueParagraph(this, "Delivery Note: ", slip.order.note)
      }
      append("        </w:tc>\n")

      appendWordCellStart(this, widthDxa = 2500, fillHex = "FFFFFF")
      val imgRel = imageRelsByOrderId[slip.order.id]
      if (imgRel != null) {
        appendWordQrDrawingParagraph(this, imgRel)
      }
      appendWordParagraph(this, "Scan QR for Map", bold = true, sizeHalfPt = 18, colorHex = "1B5E20", alignCenter = true, spacingAfter = 20)
      append("        </w:tc>\n")
      append("      </w:tr>\n")
      append("    </w:tbl>\n")
      append("    <w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"120\"/></w:pPr></w:p>\n")

      // 3. Package Items List Table
      appendWordParagraph(this, "ITEMS IN THIS PACKAGE", bold = true, sizeHalfPt = 22, colorHex = "1B5E20", spacingAfter = 60)
      append("    <w:tbl>\n")
      appendTablePr(this, widthDxa = 10320, borderColor = "D1D5DB")
      append("      <w:tblGrid><w:gridCol w:w=\"700\"/><w:gridCol w:w=\"4520\"/><w:gridCol w:w=\"1200\"/><w:gridCol w:w=\"1400\"/><w:gridCol w:w=\"1250\"/><w:gridCol w:w=\"1250\"/></w:tblGrid>\n")

      // Header row
      append("      <w:tr>\n")
      appendWordHeaderCell(this, "#", 700)
      appendWordHeaderCell(this, "Snack / Product Name", 4520)
      appendWordHeaderCell(this, "Size", 1200)
      appendWordHeaderCell(this, "SKU", 1400)
      appendWordHeaderCell(this, "Qty (pk)", 1250, alignRight = true)
      appendWordHeaderCell(this, "Packed", 1250, alignCenter = true)
      append("      </w:tr>\n")

      if (slip.items.isNotEmpty()) {
        slip.items.forEachIndexed { itemIdx, line ->
          append("      <w:tr>\n")
          appendWordDataCell(this, "${itemIdx + 1}", 700)
          appendWordDataCell(this, line.productName, 4520, bold = true)
          appendWordDataCell(this, line.packSize, 1200)
          appendWordDataCell(this, line.productCode, 1400)
          appendWordDataCell(this, "${line.quantity}", 1250, bold = true, alignRight = true)
          appendWordDataCell(this, "[   ]", 1250, alignCenter = true)
          append("      </w:tr>\n")
        }
      } else {
        append("      <w:tr>\n")
        appendWordDataCell(this, "1", 700)
        appendWordDataCell(this, slip.order.itemsSummary, 4520, bold = true)
        appendWordDataCell(this, "Standard", 1200)
        appendWordDataCell(this, slip.order.orderCode, 1400)
        appendWordDataCell(this, "${slip.order.itemCount}", 1250, bold = true, alignRight = true)
        appendWordDataCell(this, "[   ]", 1250, alignCenter = true)
        append("      </w:tr>\n")
      }

      // Total row
      append("      <w:tr>\n")
      appendWordDataCell(this, "", 700, fillHex = "F1F8E9")
      appendWordDataCell(this, "TOTAL PACKETS IN PACKAGE", 4520, bold = true, fillHex = "F1F8E9", colorHex = "1B5E20")
      appendWordDataCell(this, "", 1200, fillHex = "F1F8E9")
      appendWordDataCell(this, "", 1400, fillHex = "F1F8E9")
      appendWordDataCell(this, "$totalQty pk", 1250, bold = true, alignRight = true, fillHex = "F1F8E9", colorHex = "1B5E20")
      appendWordDataCell(this, "[   ] ALL", 1250, bold = true, alignCenter = true, fillHex = "F1F8E9", colorHex = "1B5E20")
      append("      </w:tr>\n")
      append("    </w:tbl>\n")

      append("    <w:p><w:pPr><w:spacing w:before=\"120\" w:after=\"60\"/></w:pPr></w:p>\n")

      // 4. Sticker Attachment Footer Box
      append("    <w:tbl>\n")
      appendTablePr(this, widthDxa = 10320, borderColor = "1B5E20")
      append("      <w:tblGrid><w:gridCol w:w=\"10320\"/></w:tblGrid>\n")
      append("      <w:tr>\n")
      appendWordCellStart(this, widthDxa = 10320, fillHex = "F1F8E9")
      appendWordParagraph(
        this,
        "STICK ON TOP OF PACKAGE / BAG — ${slip.packageLabel.uppercase()} • ${slip.order.shopName} (${slip.order.orderCode}) • Total: $totalQty pk",
        bold = true,
        sizeHalfPt = 20,
        colorHex = "1B5E20",
        spacingAfter = 40,
      )
      appendWordParagraph(
        this,
        "Packed By: ________________________     Verified By: ________________________",
        sizeHalfPt = 20,
        colorHex = "374151",
        spacingAfter = 20,
      )
      append("        </w:tc>\n")
      append("      </w:tr>\n")
      append("    </w:tbl>\n")
    }
  }

  // A4 portrait section properties with compact margins for bag label printing
  append("    <w:sectPr>\n")
  append("      <w:pgSz w:w=\"11906\" w:h=\"16838\"/>\n")
  append("      <w:pgMar w:top=\"720\" w:right=\"792\" w:bottom=\"720\" w:left=\"792\" w:header=\"360\" w:footer=\"360\"/>\n")
  append("    </w:sectPr>\n")
  append("  </w:body>\n")
  append("</w:document>")
}

private fun appendTablePr(sb: StringBuilder, widthDxa: Int, borderColor: String) {
  sb.append("      <w:tblPr>\n")
  sb.append("        <w:tblW w:w=\"").append(widthDxa).append("\" w:type=\"dxa\"/>\n")
  sb.append("        <w:tblBorders>\n")
  listOf("top", "left", "bottom", "right", "insideH", "insideV").forEach { edge ->
    sb.append("          <w:").append(edge).append(" w:val=\"single\" w:sz=\"6\" w:space=\"0\" w:color=\"")
      .append(borderColor).append("\"/>\n")
  }
  sb.append("        </w:tblBorders>\n")
  sb.append("        <w:tblCellMar><w:top w:w=\"90\" w:type=\"dxa\"/><w:left w:w=\"120\" w:type=\"dxa\"/><w:bottom w:w=\"90\" w:type=\"dxa\"/><w:right w:w=\"120\" w:type=\"dxa\"/></w:tblCellMar>\n")
  sb.append("      </w:tblPr>\n")
}

private fun appendWordCellStart(sb: StringBuilder, widthDxa: Int, fillHex: String? = null) {
  sb.append("        <w:tc><w:tcPr><w:tcW w:w=\"").append(widthDxa).append("\" w:type=\"dxa\"/>")
  if (fillHex != null) {
    sb.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"").append(fillHex).append("\"/>")
  }
  sb.append("<w:vAlign w:val=\"center\"/></w:tcPr>\n")
}

private fun appendWordHeaderCell(
  sb: StringBuilder,
  text: String,
  widthDxa: Int,
  alignRight: Boolean = false,
  alignCenter: Boolean = false,
) {
  appendWordCellStart(sb, widthDxa, fillHex = "E8F5E9")
  appendWordParagraph(
    sb = sb,
    text = text,
    bold = true,
    sizeHalfPt = 20,
    colorHex = "1B5E20",
    alignRight = alignRight,
    alignCenter = alignCenter,
    spacingAfter = 20,
  )
  sb.append("        </w:tc>\n")
}

private fun appendWordDataCell(
  sb: StringBuilder,
  text: String,
  widthDxa: Int,
  bold: Boolean = false,
  alignRight: Boolean = false,
  alignCenter: Boolean = false,
  fillHex: String? = null,
  colorHex: String = "111827",
) {
  appendWordCellStart(sb, widthDxa, fillHex = fillHex)
  appendWordParagraph(
    sb = sb,
    text = text,
    bold = bold,
    sizeHalfPt = 20,
    colorHex = colorHex,
    alignRight = alignRight,
    alignCenter = alignCenter,
    spacingAfter = 20,
  )
  sb.append("        </w:tc>\n")
}

private fun appendWordParagraph(
  sb: StringBuilder,
  text: String,
  bold: Boolean = false,
  sizeHalfPt: Int = 22,
  colorHex: String = "111827",
  alignRight: Boolean = false,
  alignCenter: Boolean = false,
  spacingAfter: Int = 60,
) {
  sb.append("          <w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"").append(spacingAfter).append("\"/>")
  if (alignRight) sb.append("<w:jc w:val=\"right\"/>")
  else if (alignCenter) sb.append("<w:jc w:val=\"center\"/>")
  sb.append("</w:pPr><w:r><w:rPr>")
  if (bold) sb.append("<w:b/>")
  sb.append("<w:color w:val=\"").append(colorHex).append("\"/>")
  sb.append("<w:sz w:val=\"").append(sizeHalfPt).append("\"/><w:szCs w:val=\"").append(sizeHalfPt).append("\"/>")
  sb.append("</w:rPr><w:t xml:space=\"preserve\">").append(escapeXmlText(text)).append("</w:t></w:r></w:p>\n")
}

private fun appendWordLabelValueParagraph(sb: StringBuilder, label: String, value: String) {
  sb.append("          <w:p><w:pPr><w:spacing w:before=\"0\" w:after=\"50\"/></w:pPr>")
  sb.append("<w:r><w:rPr><w:b/><w:color w:val=\"1B5E20\"/><w:sz w:val=\"20\"/><w:szCs w:val=\"20\"/></w:rPr>")
  sb.append("<w:t xml:space=\"preserve\">").append(escapeXmlText(label)).append("</w:t></w:r>")
  sb.append("<w:r><w:rPr><w:color w:val=\"111827\"/><w:sz w:val=\"20\"/><w:szCs w:val=\"20\"/></w:rPr>")
  sb.append("<w:t xml:space=\"preserve\">").append(escapeXmlText(value)).append("</w:t></w:r>")
  sb.append("</w:p>\n")
}

private fun appendWordQrDrawingParagraph(sb: StringBuilder, img: WordImageRel) {
  sb.append("          <w:p><w:pPr><w:jc w:val=\"center\"/><w:spacing w:before=\"0\" w:after=\"40\"/></w:pPr>")
  sb.append("<w:r><w:drawing>")
  sb.append("<wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">")
  sb.append("<wp:extent cx=\"").append(WORD_QR_EMU_SIZE).append("\" cy=\"").append(WORD_QR_EMU_SIZE).append("\"/>")
  sb.append("<wp:docPr id=\"").append(img.docPrId).append("\" name=\"QR_").append(img.docPrId).append("\"/>")
  sb.append("<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">")
  sb.append("<pic:pic><pic:nvPicPr><pic:cNvPr id=\"").append(img.docPrId).append("\" name=\"")
    .append(escapeXmlText(img.fileName)).append("\"/><pic:cNvPicPr/></pic:nvPicPr>")
  sb.append("<pic:blipFill><a:blip r:embed=\"").append(img.relId).append("\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>")
  sb.append("<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"").append(WORD_QR_EMU_SIZE).append("\" cy=\"").append(WORD_QR_EMU_SIZE)
    .append("\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr>")
  sb.append("</pic:pic></a:graphicData></a:graphic>")
  sb.append("</wp:inline>")
  sb.append("</w:drawing></w:r></w:p>\n")
}

private fun escapeXmlText(input: String): String {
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

private fun escapeHtml(input: String): String {
  if (input.isEmpty()) return ""
  val sb = StringBuilder(input.length)
  for (ch in input) {
    when (ch) {
      '&' -> sb.append("&amp;")
      '<' -> sb.append("&lt;")
      '>' -> sb.append("&gt;")
      '"' -> sb.append("&quot;")
      '\'' -> sb.append("&#39;")
      else -> sb.append(ch)
    }
  }
  return sb.toString()
}
