package com.textextractor

import com.facebook.react.module.annotations.ReactModule
import com.facebook.react.uimanager.SimpleViewManager
import com.facebook.react.uimanager.ThemedReactContext
import com.facebook.react.uimanager.ViewManagerDelegate
import com.facebook.react.viewmanagers.TextExtractorViewManagerDelegate
import com.facebook.react.viewmanagers.TextExtractorViewManagerInterface

@ReactModule(name = TextExtractorViewManager.NAME)
class TextExtractorViewManager :
    SimpleViewManager<SelectableImageView>(), TextExtractorViewManagerInterface<SelectableImageView> {
  private val delegate = TextExtractorViewManagerDelegate(this)

  override fun getDelegate(): ViewManagerDelegate<SelectableImageView> = delegate

  override fun getName() = NAME

  override fun createViewInstance(context: ThemedReactContext) = SelectableImageView(context)

  override fun setUri(view: SelectableImageView, value: String?) = view.setUri(value)

  override fun setScript(view: SelectableImageView, value: String?) = view.setScript(value)

  override fun setResizeMode(view: SelectableImageView, value: String?) = view.setResizeMode(value ?: "contain")

  override fun setSelectable(view: SelectableImageView, value: Boolean) = view.setTextSelectable(value)

  override fun setLinks(view: SelectableImageView, value: Boolean) = view.setLinksEnabled(value)

  override fun setSelectionColor(view: SelectableImageView, value: Int?) = view.setSelectionColor(value)

  override fun onDropViewInstance(view: SelectableImageView) {
    super.onDropViewInstance(view)
    view.setUri(null)
  }

  companion object {
    const val NAME = "TextExtractorView"
  }
}
