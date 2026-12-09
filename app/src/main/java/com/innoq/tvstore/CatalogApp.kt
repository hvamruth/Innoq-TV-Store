package com.innoq.tvstore

data class CatalogApp(
    val id: String,
    val name: String,
    val packageName: String,
    val developer: String,
    val description: String,
    val category: String,
    val version: String,
    val apkUrl: String?,
    val sha256: String?,
    val sourceStore: String?,
    val storeUrl: String?
)
