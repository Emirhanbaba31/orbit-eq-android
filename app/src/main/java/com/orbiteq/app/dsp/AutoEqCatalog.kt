package com.orbiteq.app.dsp

import com.orbiteq.app.model.CustomHeadphoneProfile
import java.util.Locale

enum class CatalogCategory {
    Q30,
    OVER_EAR,
    TWS,
    IEM,
    STUDIO,
}

data class CatalogHeadphoneEntry(
    val catalogId: String,
    val name: String,
    val gains31Db: List<Float>,
    val brand: String,
    val category: CatalogCategory,
    /** Independent measurements behind the curve. */
    val measurements: Int,
)

/**
 * Corrections towards the Harman target for popular headphones, usable without a connection.
 *
 * Every curve is the median of all measurements of that model in the AutoEq project (MIT, licenses/AutoEq-MIT.txt),
 * read on 2026-12-22 and averaged over 1/3 octaves; [MeasuredCurve] explains what happens above 8 kHz. ANC headphones
 * were measured with noise cancelling on unless the name says otherwise.
 */
object AutoEqCatalog {

    val entries: List<CatalogHeadphoneEntry> = listOf(
        entry(
            "catalog_soundcore_q30", "Soundcore Life Q30 (ANC on)", "Soundcore", CatalogCategory.Q30, 3,
            -6.7f, -5.3f, -4.7f, -5.7f, -6.9f, -7.0f, -6.8f, -7.3f, -7.2f, -5.5f, -2.6f, -0.9f, -0.8f, -1.6f, -3.6f, 0.7f,
            2.0f, 2.0f, 1.9f, 1.7f, -0.4f, -2.0f, 2.7f, 3.6f, 1.6f, 0.9f, -0.6f, -3.1f, -3.0f, -2.2f, -2.5f,
        ),
        entry(
            "catalog_soundcore_q30_anc_off", "Soundcore Life Q30 (ANC off)", "Soundcore", CatalogCategory.Q30, 1,
            -11.7f, -12.5f, -13.3f, -13.3f, -11.9f, -11.7f, -13.7f, -14.0f, -12.5f, -10.8f, -7.7f, -4.0f, -1.3f, 0.8f, 3.2f, 3.9f,
            3.0f, 2.0f, -0.4f, -0.7f, -1.3f, -0.6f, 3.1f, 2.9f, 1.3f, 0.2f, -2.8f, -5.0f, -4.8f, -4.6f, -4.0f,
        ),
        entry(
            "catalog_soundcore_q45", "Soundcore Space Q45", "Soundcore", CatalogCategory.OVER_EAR, 4,
            -5.1f, -5.1f, -5.1f, -4.5f, -3.6f, -2.9f, -3.2f, -3.9f, -3.6f, -1.0f, 0.5f, 1.4f, 1.7f, 2.0f, 1.8f, -1.3f,
            -1.2f, -2.6f, -3.1f, -2.9f, -1.2f, 0.9f, 3.9f, 2.0f, -0.7f, -3.2f, -0.1f, -0.7f, -1.0f, -1.7f, -1.9f,
        ),
        entry(
            "catalog_soundcore_space_one", "Soundcore Space One", "Soundcore", CatalogCategory.OVER_EAR, 2,
            -5.3f, -5.1f, -5.1f, -5.6f, -5.5f, -5.0f, -5.4f, -5.8f, -5.0f, -2.8f, -0.4f, 1.8f, 2.0f, 1.2f, 3.0f, 2.7f,
            0.6f, -1.8f, -4.0f, -4.7f, -2.6f, 0.2f, 2.0f, -0.2f, -0.5f, -2.8f, -8.0f, -7.9f, -5.0f, -2.8f, -1.2f,
        ),
        entry(
            "catalog_soundcore_q35", "Soundcore Life Q35", "Soundcore", CatalogCategory.OVER_EAR, 2,
            -8.6f, -8.3f, -7.9f, -7.4f, -6.9f, -6.7f, -6.6f, -6.2f, -5.1f, -2.5f, 0.1f, 1.0f, 0.9f, 0.3f, -0.6f, -0.2f,
            1.1f, 0.6f, -1.6f, -1.2f, -2.2f, -1.6f, 3.4f, 4.8f, 2.3f, 0.7f, -1.8f, -3.1f, -3.1f, -3.1f, -2.7f,
        ),
        entry(
            "catalog_soundcore_q20", "Soundcore Life Q20", "Soundcore", CatalogCategory.OVER_EAR, 1,
            -7.1f, -6.4f, -6.0f, -6.2f, -7.1f, -8.4f, -8.8f, -7.5f, -5.6f, -3.4f, -1.7f, 0.0f, 1.2f, 2.0f, 2.3f, 1.8f,
            0.3f, -1.3f, -1.0f, 1.3f, 0.8f, -2.3f, -3.3f, -0.7f, 1.2f, -1.2f, -4.0f, -2.4f, -0.9f, -0.1f, 0.3f,
        ),
        entry(
            "catalog_soundcore_liberty_4_nc", "Soundcore Liberty 4 NC", "Soundcore", CatalogCategory.TWS, 3,
            -2.4f, -3.3f, -4.8f, -5.5f, -5.9f, -6.7f, -7.8f, -6.7f, -5.2f, -4.0f, -3.3f, -2.8f, -2.2f, -1.5f, -0.6f, 0.1f,
            0.7f, 1.3f, 1.6f, 2.2f, 2.2f, 1.3f, 0.6f, 0.8f, -0.2f, -3.3f, -3.7f, -2.7f, -1.5f, -1.3f, -1.1f,
        ),
        entry(
            "catalog_sony_xm3", "Sony WH-1000XM3", "Sony", CatalogCategory.OVER_EAR, 4,
            -3.6f, -3.8f, -4.1f, -4.2f, -4.2f, -4.5f, -5.3f, -6.2f, -6.8f, -6.1f, -4.6f, -2.9f, -1.6f, -1.2f, -1.6f, -1.0f,
            0.5f, 1.6f, 3.3f, 1.7f, 1.6f, 0.4f, 2.3f, 4.8f, 3.6f, 2.1f, 0.1f, -0.3f, 1.3f, 1.6f, 1.4f,
        ),
        entry(
            "catalog_sony_xm4", "Sony WH-1000XM4", "Sony", CatalogCategory.OVER_EAR, 4,
            -4.1f, -4.3f, -4.2f, -4.1f, -4.0f, -4.0f, -4.6f, -6.0f, -6.8f, -6.0f, -4.9f, -3.3f, -1.5f, 0.0f, -0.5f, -0.8f,
            0.3f, 0.7f, 0.4f, 1.0f, 4.1f, 3.4f, 1.4f, 0.1f, -1.6f, 0.0f, -1.4f, 0.0f, 0.2f, 0.1f, 0.2f,
        ),
        entry(
            "catalog_sony_xm5", "Sony WH-1000XM5", "Sony", CatalogCategory.OVER_EAR, 3,
            -4.6f, -4.6f, -4.5f, -4.3f, -3.9f, -3.6f, -4.0f, -4.9f, -5.7f, -5.7f, -5.3f, -4.2f, -2.3f, -1.3f, -0.3f, 1.4f,
            2.2f, 3.0f, 3.2f, 1.9f, 1.0f, 1.4f, -1.0f, -0.9f, 0.0f, -1.0f, 0.9f, 2.1f, 1.7f, 1.6f, 1.3f,
        ),
        entry(
            "catalog_sony_wf_xm4", "Sony WF-1000XM4", "Sony", CatalogCategory.TWS, 6,
            1.4f, 1.0f, 0.7f, 0.4f, 0.3f, 0.1f, -0.5f, -1.2f, -2.0f, -2.4f, -2.4f, -2.3f, -2.0f, -1.8f, -1.3f, -0.6f,
            0.3f, 0.6f, 0.9f, 1.6f, 1.8f, 1.8f, 2.9f, 3.9f, 5.3f, 7.0f, 6.9f, 4.3f, 1.0f, 0.5f, -0.2f,
        ),
        entry(
            "catalog_sony_wf_xm5", "Sony WF-1000XM5", "Sony", CatalogCategory.TWS, 5,
            -0.8f, -1.0f, -1.1f, -1.0f, -1.0f, -1.1f, -1.6f, -2.4f, -3.0f, -3.2f, -2.7f, -2.2f, -1.6f, -0.6f, -0.3f, 0.1f,
            0.7f, 1.0f, 0.9f, 0.3f, 0.2f, 0.9f, 1.9f, 2.1f, 0.5f, 0.8f, 0.5f, -0.7f, 0.9f, 1.9f, 1.4f,
        ),
        entry(
            "catalog_sony_ult_wear", "Sony ULT Wear", "Sony", CatalogCategory.OVER_EAR, 2,
            -7.9f, -7.7f, -7.4f, -6.8f, -6.2f, -6.4f, -8.3f, -9.7f, -9.0f, -7.3f, -5.7f, -3.6f, -1.8f, -1.1f, -1.2f, -1.2f,
            -0.1f, 0.4f, 0.5f, 2.1f, 3.2f, 4.2f, 4.3f, 5.6f, 3.6f, 0.8f, 1.2f, 0.7f, 0.4f, 0.4f, 0.2f,
        ),
        entry(
            "catalog_airpods_pro_2", "Apple AirPods Pro 2", "Apple", CatalogCategory.TWS, 4,
            0.5f, 0.2f, 0.0f, 0.3f, 0.8f, 1.4f, 1.5f, 0.8f, -0.1f, -0.9f, -1.2f, -1.4f, -1.4f, -1.9f, -1.4f, -0.4f,
            -0.1f, 0.8f, 1.5f, 1.0f, 1.5f, 2.2f, 1.4f, 2.7f, 2.6f, 1.0f, 1.0f, 1.1f, 0.7f, 0.5f, 0.7f,
        ),
        entry(
            "catalog_apple_airpods_max", "Apple AirPods Max", "Apple", CatalogCategory.OVER_EAR, 3,
            -3.5f, -3.1f, -2.4f, -1.8f, -1.6f, -1.3f, -1.1f, -0.9f, -1.3f, -1.8f, -2.0f, -1.9f, -0.8f, -0.3f, -0.5f, -0.6f,
            -1.1f, -1.4f, -0.7f, 1.3f, 2.6f, 2.9f, 3.2f, 4.7f, 5.0f, 4.1f, 3.7f, 1.4f, -0.4f, -1.7f, -2.2f,
        ),
        entry(
            "catalog_apple_airpods_3", "Apple AirPods 3", "Apple", CatalogCategory.TWS, 1,
            6.1f, 6.1f, 6.1f, 6.1f, 4.7f, 1.9f, 0.2f, -0.6f, -1.0f, -1.3f, -1.1f, -0.3f, 0.7f, 1.4f, 1.7f, 1.8f,
            1.6f, 0.5f, -1.0f, -2.7f, -2.2f, -1.2f, 0.7f, 1.6f, -1.3f, 0.6f, 1.8f, 1.7f, 0.9f, 0.3f, -0.1f,
        ),
        entry(
            "catalog_galaxy_buds2_pro", "Samsung Galaxy Buds2 Pro", "Samsung", CatalogCategory.TWS, 5,
            -2.0f, -2.1f, -2.1f, -1.6f, -1.1f, -0.7f, -0.7f, -0.8f, -1.0f, -1.0f, -0.9f, -0.9f, -0.8f, -0.6f, 0.0f, 0.0f,
            0.2f, 0.7f, 0.3f, 1.1f, 1.1f, 1.3f, -1.5f, -0.8f, -0.4f, 1.3f, 1.9f, 0.0f, -0.8f, -1.2f, -1.4f,
        ),
        entry(
            "catalog_samsung_buds3_pro", "Samsung Galaxy Buds3 Pro", "Samsung", CatalogCategory.TWS, 2,
            -3.7f, -4.8f, -4.4f, -4.2f, -4.2f, -3.9f, -3.4f, -2.7f, -2.3f, -2.2f, -1.7f, -0.8f, 0.2f, 1.1f, 1.6f, 1.0f,
            0.1f, 0.1f, -0.9f, -0.8f, -0.3f, 0.4f, 0.1f, 1.6f, 0.2f, -0.6f, -1.5f, -1.7f, -1.2f, -0.7f, -0.3f,
        ),
        entry(
            "catalog_samsung_buds_fe", "Samsung Galaxy Buds FE", "Samsung", CatalogCategory.TWS, 3,
            -4.5f, -3.6f, -3.3f, -2.9f, -2.2f, -1.6f, -1.1f, -1.0f, -1.2f, -1.3f, -1.3f, -1.4f, -1.2f, -0.8f, -0.6f, 0.1f,
            1.3f, 0.5f, -0.3f, -0.5f, 0.1f, 1.0f, 1.3f, 0.9f, 0.2f, -1.2f, -0.6f, -0.5f, -0.3f, -0.3f, -0.2f,
        ),
        entry(
            "catalog_sennheiser_hd600", "Sennheiser HD 600", "Sennheiser", CatalogCategory.STUDIO, 8,
            6.5f, 6.5f, 6.5f, 6.4f, 6.0f, 5.3f, 3.7f, 2.3f, 0.7f, -0.4f, -0.9f, -0.7f, -0.1f, 0.4f, 0.6f, 0.8f,
            0.6f, 0.0f, -0.5f, -0.2f, 0.8f, 0.1f, -1.0f, 0.7f, 1.6f, 1.7f, 3.1f, 2.8f, 0.7f, -1.1f, -2.0f,
        ),
        entry(
            "catalog_sennheiser_hd650", "Sennheiser HD 650", "Sennheiser", CatalogCategory.STUDIO, 7,
            6.7f, 6.7f, 6.7f, 6.3f, 5.2f, 4.0f, 2.9f, 1.5f, 0.0f, -1.0f, -1.4f, -1.3f, -0.6f, 0.0f, 0.3f, 0.6f,
            0.5f, 0.3f, -0.3f, 0.5f, 1.4f, 0.7f, -1.0f, 1.2f, 1.5f, 2.0f, 4.5f, 2.7f, 1.1f, -0.6f, -1.9f,
        ),
        entry(
            "catalog_sennheiser_hd560s", "Sennheiser HD 560S", "Sennheiser", CatalogCategory.STUDIO, 7,
            6.3f, 6.2f, 6.0f, 5.1f, 4.0f, 3.3f, 2.7f, 2.0f, 0.9f, 0.1f, -0.3f, 0.0f, 0.6f, 0.7f, 0.6f, 0.8f,
            0.4f, -0.7f, -1.0f, -0.4f, 0.7f, 0.1f, -0.9f, -1.0f, -1.2f, 0.5f, 3.2f, 2.9f, 0.5f, -1.4f, -2.8f,
        ),
        entry(
            "catalog_sennheiser_momentum_4", "Sennheiser Momentum 4", "Sennheiser", CatalogCategory.OVER_EAR, 4,
            -8.7f, -8.6f, -8.5f, -8.0f, -6.9f, -5.6f, -4.5f, -3.9f, -4.2f, -4.3f, -3.6f, -2.7f, -2.0f, -1.0f, -0.5f, 0.1f,
            -0.4f, -1.4f, 0.6f, 2.8f, 4.3f, 3.1f, 1.1f, 0.1f, -0.9f, -0.8f, 0.5f, 0.5f, 0.1f, -0.3f, -0.7f,
        ),
        entry(
            "catalog_beyerdynamic_dt770_80", "Beyerdynamic DT 770 Pro (80 Ohm)", "Beyerdynamic", CatalogCategory.STUDIO, 3,
            2.1f, 1.1f, -0.1f, -1.0f, -1.4f, -0.7f, 2.2f, -0.9f, -1.7f, 0.6f, 2.9f, 1.2f, -0.3f, -0.7f, -0.6f, -0.5f,
            -0.7f, -1.3f, -0.6f, 0.5f, -0.1f, -1.1f, 1.0f, 1.3f, -2.3f, -3.0f, -2.1f, -1.4f, -1.1f, -2.1f, -2.5f,
        ),
        entry(
            "catalog_beyerdynamic_dt990", "Beyerdynamic DT 990 Pro", "Beyerdynamic", CatalogCategory.STUDIO, 6,
            5.3f, 5.1f, 4.7f, 3.5f, 2.3f, 1.0f, 0.2f, -1.1f, -1.9f, -2.4f, -2.3f, -1.5f, -0.3f, 0.5f, 0.9f, 1.5f,
            1.0f, 0.1f, 0.1f, 0.6f, 0.8f, 0.1f, -1.3f, -0.3f, -0.5f, -4.2f, -4.8f, -4.9f, -3.7f, -3.8f, -3.6f,
        ),
        entry(
            "catalog_bose_qc45", "Bose QuietComfort 45", "Bose", CatalogCategory.OVER_EAR, 3,
            0.6f, 0.4f, 0.0f, -0.2f, -0.4f, -0.4f, -1.2f, -1.9f, -2.1f, -2.2f, -2.0f, -1.2f, -0.1f, 0.9f, 1.0f, 1.3f,
            1.4f, 1.4f, 1.3f, -0.5f, -1.1f, -1.9f, 0.4f, -0.3f, -3.1f, -1.1f, 1.4f, 0.4f, -0.9f, -1.9f, -2.3f,
        ),
        entry(
            "catalog_bose_qc_ultra", "Bose QuietComfort Ultra", "Bose", CatalogCategory.OVER_EAR, 4,
            -4.4f, -5.8f, -6.5f, -6.0f, -5.2f, -4.7f, -4.7f, -4.1f, -2.5f, -1.7f, -1.1f, 0.0f, 0.5f, 1.1f, 1.1f, 1.0f,
            0.7f, -0.3f, -0.6f, 0.7f, -0.3f, -2.1f, 0.2f, 0.7f, 0.6f, 0.6f, 1.0f, 0.6f, 0.5f, 0.0f, -0.1f,
        ),
        entry(
            "catalog_jbl_tune_720bt", "JBL Tune 720BT", "JBL", CatalogCategory.OVER_EAR, 1,
            2.2f, 2.0f, 1.2f, -1.1f, -2.3f, -3.3f, -4.0f, -4.3f, -3.2f, -0.5f, -0.1f, -0.5f, -1.0f, -1.5f, -1.8f, -1.6f,
            0.2f, 2.5f, 3.0f, 3.0f, 1.4f, -1.0f, -2.5f, -0.2f, 2.2f, -1.3f, -0.5f, -2.1f, -2.2f, -2.2f, -1.9f,
        ),
        entry(
            "catalog_jbl_live_660nc", "JBL Live 660NC", "JBL", CatalogCategory.OVER_EAR, 1,
            -1.2f, -1.6f, -2.2f, -2.9f, -3.8f, -4.4f, -3.4f, -2.2f, -0.5f, 2.2f, 1.5f, -0.2f, -0.5f, -0.4f, -0.3f, 0.2f,
            -0.2f, -1.0f, 0.0f, 0.2f, 0.5f, 0.6f, -0.5f, 0.4f, 0.7f, -4.2f, -2.8f, -2.6f, -2.0f, -1.8f, -1.6f,
        ),
        entry(
            "catalog_ath_m50x", "Audio-Technica ATH-M50x", "Audio-Technica", CatalogCategory.STUDIO, 8,
            1.2f, 0.3f, -0.6f, -1.2f, -1.1f, 0.6f, -0.1f, -2.2f, -3.5f, -3.3f, -2.4f, 0.4f, 2.4f, 2.1f, 0.6f, -0.3f,
            -0.7f, -0.6f, -0.2f, -0.7f, -0.7f, -0.8f, 0.2f, -1.4f, 0.1f, 1.8f, 1.6f, 0.4f, -1.0f, -1.9f, -2.3f,
        ),
        entry(
            "catalog_moondrop_chu_2", "Moondrop Chu II", "Moondrop", CatalogCategory.IEM, 6,
            -2.6f, -2.7f, -2.5f, -2.1f, -1.8f, -1.5f, -1.6f, -1.8f, -2.4f, -2.6f, -2.3f, -1.7f, -0.9f, 0.0f, 0.7f, 1.4f,
            1.6f, 1.1f, 0.5f, 0.2f, 0.2f, -0.2f, -0.9f, -0.3f, 1.1f, 2.7f, 0.6f, -0.8f, -0.6f, -0.7f, -0.5f,
        ),
        entry(
            "catalog_moondrop_aria_2", "Moondrop Aria 2", "Moondrop", CatalogCategory.IEM, 3,
            2.0f, 1.7f, 1.4f, 1.2f, 0.9f, 0.5f, -0.2f, -1.2f, -2.2f, -2.7f, -2.5f, -2.0f, -1.1f, -0.1f, 0.7f, 1.4f,
            1.6f, 1.4f, 0.4f, -0.2f, -0.4f, -0.2f, 1.1f, 1.2f, 2.4f, 3.9f, 2.1f, 0.5f, -0.3f, -0.6f, -1.1f,
        ),
        entry(
            "catalog_truthear_zero_red", "Truthear Zero:Red", "Truthear", CatalogCategory.IEM, 15,
            0.2f, 0.2f, 0.1f, 0.4f, 0.6f, 0.6f, 0.5f, 0.4f, 0.4f, 0.5f, 0.3f, -0.1f, -0.5f, -0.5f, -0.3f, 0.0f,
            0.2f, -0.1f, -0.4f, -0.2f, 0.4f, 0.8f, 0.4f, 0.7f, 2.3f, 2.6f, 2.2f, 1.3f, 0.2f, -0.5f, -0.8f,
        ),
        entry(
            "catalog_truthear_hexa", "Truthear Hexa", "Truthear", CatalogCategory.IEM, 12,
            -0.7f, -0.3f, 0.4f, 1.0f, 1.5f, 1.9f, 1.6f, 0.8f, 0.0f, -0.8f, -1.1f, -1.1f, -0.8f, -0.5f, -0.1f, 0.4f,
            0.5f, 0.3f, -0.2f, 0.3f, 1.1f, 1.0f, 0.3f, 2.4f, 3.7f, 3.0f, 0.8f, -0.5f, -0.4f, -1.4f, -1.4f,
        ),
    )

    private val byId = entries.associateBy { it.catalogId }

    /** Sound modes of the Q30 that were once listed without a measurement behind them. */
    private val withdrawnQ30Ids = setOf("catalog_soundcore_q30_transparency", "catalog_soundcore_q30_warm_vocal")

    private const val SOURCE_LABEL = "AutoEQ Catalog"

    fun filter(
        query: String,
        category: CatalogCategory? = null,
    ): List<CatalogHeadphoneEntry> {
        val needle = query.trim().lowercase(Locale.ROOT)
        return entries.filter { entry ->
            val categoryMatch = category == null || entry.category == category
            val queryMatch = needle.isEmpty() ||
                entry.name.lowercase(Locale.ROOT).contains(needle) ||
                entry.brand.lowercase(Locale.ROOT).contains(needle)
            categoryMatch && queryMatch
        }
    }

    fun toCustomProfile(entry: CatalogHeadphoneEntry): CustomHeadphoneProfile = CustomHeadphoneProfile(
        id = entry.catalogId,
        name = entry.name,
        gains31Db = entry.gains31Db,
        sourceLabel = SOURCE_LABEL,
    )

    /** Profiles picked from an older version of this list keep their id but get the measured curve. */
    fun refresh(profiles: List<CustomHeadphoneProfile>): List<CustomHeadphoneProfile> = profiles.map { profile ->
        val entry = if (profile.sourceLabel != SOURCE_LABEL) {
            null
        } else {
            byId[if (profile.id in withdrawnQ30Ids) "catalog_soundcore_q30" else profile.id]
        }
        if (entry == null) profile else toCustomProfile(entry).copy(id = profile.id)
    }

    private fun entry(
        id: String,
        name: String,
        brand: String,
        category: CatalogCategory,
        measurements: Int,
        vararg gainsDb: Float,
    ) = CatalogHeadphoneEntry(id, name, gainsDb.toList(), brand, category, measurements)
}
