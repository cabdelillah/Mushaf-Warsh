package com.mushaf.shared.di

import com.mushaf.shared.data.QuranRepository
import com.mushaf.shared.data.SqlDelightQuranRepository
import org.koin.core.context.startKoin
import org.koin.dsl.KoinAppDeclaration
import org.koin.dsl.module

/**
 * Shared DI. A platform module must provide a [com.mushaf.shared.data.DatabaseDriverFactory]
 * (Android supplies one built with the app Context).
 */
val sharedModule = module {
    single<QuranRepository> { SqlDelightQuranRepository(get()) }
}

fun initKoin(appDeclaration: KoinAppDeclaration = {}) = startKoin {
    appDeclaration()
    modules(sharedModule)
}
