package com.textextractor

import com.facebook.react.BaseReactPackage
import com.facebook.react.bridge.NativeModule
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.module.model.ReactModuleInfo
import com.facebook.react.module.model.ReactModuleInfoProvider
import com.facebook.react.uimanager.ViewManager

class TextExtractorPackage : BaseReactPackage() {
  override fun getModule(name: String, reactContext: ReactApplicationContext): NativeModule? =
      if (name == TextExtractorModule.NAME) TextExtractorModule(reactContext) else null

  override fun createViewManagers(reactContext: ReactApplicationContext): List<ViewManager<*, *>> =
      listOf(TextExtractorViewManager())

  override fun getReactModuleInfoProvider() = ReactModuleInfoProvider {
    val name = TextExtractorModule.NAME
    mapOf(name to ReactModuleInfo(name, name, false, false, false, true))
  }
}
