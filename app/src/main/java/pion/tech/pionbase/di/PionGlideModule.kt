package pion.tech.pionbase.di

import android.content.Context
import com.bumptech.glide.GlideBuilder
import com.bumptech.glide.annotation.GlideModule
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.cache.InternalCacheDiskCacheFactory
import com.bumptech.glide.load.engine.cache.LruResourceCache
import com.bumptech.glide.load.engine.bitmap_recycle.LruBitmapPool
import com.bumptech.glide.module.AppGlideModule
import com.bumptech.glide.request.RequestOptions

private const val IMAGE_DISK_CACHE_DIR = "glide-image-cache"
private const val IMAGE_DISK_CACHE_SIZE_BYTES = 250L * 1024L * 1024L
private const val MEMORY_CACHE_SCREENS = 2f
private const val BITMAP_POOL_SCREENS = 3f

@GlideModule
class PionGlideModule : AppGlideModule() {
    override fun applyOptions(
        context: Context,
        builder: GlideBuilder,
    ) {
        val memoryCalculator =
            com.bumptech.glide.load.engine.cache.MemorySizeCalculator
                .Builder(context)
                .setMemoryCacheScreens(MEMORY_CACHE_SCREENS)
                .setBitmapPoolScreens(BITMAP_POOL_SCREENS)
                .build()

        builder
            .setMemoryCache(LruResourceCache(memoryCalculator.memoryCacheSize.toLong()))
            .setBitmapPool(LruBitmapPool(memoryCalculator.bitmapPoolSize.toLong()))
            .setDiskCache(
                InternalCacheDiskCacheFactory(
                    context,
                    IMAGE_DISK_CACHE_DIR,
                    IMAGE_DISK_CACHE_SIZE_BYTES,
                ),
            ).setDefaultRequestOptions(
                RequestOptions()
                    .format(DecodeFormat.PREFER_RGB_565)
                    .disallowHardwareConfig(),
            )
    }

    override fun isManifestParsingEnabled(): Boolean = false
}
