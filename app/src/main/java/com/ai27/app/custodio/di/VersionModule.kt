package com.ai27.app.custodio.di

import com.ai27.app.custodio.data.version.VersionNueva
import com.ai27.app.custodio.data.version.VersionNuevaGitHub
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Enlaza el aviso de versión nueva con su implementación sobre GitHub Releases (DEC-189). */
@Module
@InstallIn(SingletonComponent::class)
abstract class VersionModule {

    @Binds
    abstract fun enlazaVersionNueva(github: VersionNuevaGitHub): VersionNueva
}
