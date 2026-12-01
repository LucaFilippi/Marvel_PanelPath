package com.lucafilippi.panelpath.security

import android.content.Context
import com.lucafilippi.panelpath.data.ComicProvider
import com.lucafilippi.panelpath.data.ProviderLogin
import org.json.JSONArray

internal class ProviderCredentials(context: Context) {
    private val stores = ComicProvider.entries.associateWith {
        TokenStore(context, "catalog_credential_${it.name}", "panelpath_catalog_${it.name}")
    }
    private val legacy = TokenStore(context)

    fun read(provider: ComicProvider): ProviderLogin? = stores.getValue(provider).read()?.let {
        runCatching { JSONArray(it).let { values -> ProviderLogin(values.getString(0), values.getString(1)) } }.getOrNull()
    }

    fun legacyMetronToken() = legacy.read()
    fun hasLegacyMetronToken() = legacy.hasToken()
    fun configured(provider: ComicProvider) =
        stores.getValue(provider).hasToken() || (provider == ComicProvider.METRON && hasLegacyMetronToken())

    fun save(provider: ComicProvider, login: ProviderLogin) {
        stores.getValue(provider).save(JSONArray().put(login.username).put(login.password).toString())
        if (provider == ComicProvider.METRON) legacy.delete()
    }

    fun delete(provider: ComicProvider) {
        stores.getValue(provider).delete()
        if (provider == ComicProvider.METRON) legacy.delete()
    }
}
