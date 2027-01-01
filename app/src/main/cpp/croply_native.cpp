#include <jni.h>
#include <android/bitmap.h>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

namespace {

inline uint8_t clampU8(float v) {
    if (v <= 0.0f) return 0;
    if (v >= 255.0f) return 255;
    return static_cast<uint8_t>(std::lround(v));
}

inline uint8_t clampU8Int(int v) {
    if (v <= 0) return 0;
    if (v >= 255) return 255;
    return static_cast<uint8_t>(v);
}

// Android ANDROID_BITMAP_FORMAT_RGBA_8888 is little-endian 0xAABBGGRR in memory.
inline uint8_t pixR(uint32_t p) { return static_cast<uint8_t>(p & 0xFFu); }
inline uint8_t pixG(uint32_t p) { return static_cast<uint8_t>((p >> 8) & 0xFFu); }
inline uint8_t pixB(uint32_t p) { return static_cast<uint8_t>((p >> 16) & 0xFFu); }
inline uint8_t pixA(uint32_t p) { return static_cast<uint8_t>((p >> 24) & 0xFFu); }

inline uint32_t packRGBA(uint8_t r, uint8_t g, uint8_t b, uint8_t a) {
    return (static_cast<uint32_t>(a) << 24) |
           (static_cast<uint32_t>(b) << 16) |
           (static_cast<uint32_t>(g) << 8) |
           static_cast<uint32_t>(r);
}

class BitmapLockGuard {
public:
    BitmapLockGuard(JNIEnv* env, jobject bmp) : env_(env), bmp_(bmp) {
        if (env_ == nullptr || bmp_ == nullptr || AndroidBitmap_getInfo(env_, bmp_, &info_) != ANDROID_BITMAP_RESULT_SUCCESS) {
            return;
        }
        if (info_.format != ANDROID_BITMAP_FORMAT_RGBA_8888) {
            return;
        }
        if (AndroidBitmap_lockPixels(env_, bmp_, &pixels_) == ANDROID_BITMAP_RESULT_SUCCESS) {
            locked_ = true;
        }
    }

    ~BitmapLockGuard() {
        if (locked_) {
            AndroidBitmap_unlockPixels(env_, bmp_);
        }
    }

    bool ok() const {
        return locked_ && pixels_ != nullptr &&
               info_.width > 0 && info_.height > 0 &&
               info_.width <= 32768u && info_.height <= 32768u &&
               (info_.stride % 4u) == 0u &&
               static_cast<uint64_t>(info_.stride) >= static_cast<uint64_t>(info_.width) * 4ULL;
    }
    uint32_t* data() const { return static_cast<uint32_t*>(pixels_); }
    int width() const { return static_cast<int>(info_.width); }
    int height() const { return static_cast<int>(info_.height); }
    int stridePixels() const { return static_cast<int>(info_.stride / 4); }

private:
    JNIEnv* env_;
    jobject bmp_;
    AndroidBitmapInfo info_{};
    void* pixels_ = nullptr;
    bool locked_ = false;
};

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_glassedit_app_processing_cpp_CroplyNativeBridge_nativeRetouchInPlace(
    JNIEnv* env,
    jobject /*thiz*/,
    jobject bitmap,
    jfloat smoothSkin,
    jfloat whitenTeeth,
    jboolean reduceRedEye,
    jfloat portraitBoost,
    jfloat removeBlemishes
) {
    BitmapLockGuard lock(env, bitmap);
    if (!lock.ok()) return JNI_FALSE;

    const int w = lock.width();
    const int h = lock.height();
    const int stride = lock.stridePixels();
    uint32_t* dst = lock.data();

    const float smooth = std::clamp(static_cast<float>(smoothSkin), 0.0f, 1.0f);
    const float whiten = std::clamp(static_cast<float>(whitenTeeth), 0.0f, 1.0f);
    const float boost = std::clamp(static_cast<float>(portraitBoost), 0.0f, 1.0f);
    const float blemish = std::clamp(static_cast<float>(removeBlemishes), 0.0f, 1.0f);

    const bool needsNeighborCopy = (blemish > 0.02f && w > 6 && h > 6) || (smooth > 0.02f && w > 4 && h > 4);
    std::vector<uint32_t> src;
    if (needsNeighborCopy) {
        try {
            const size_t totalStridePixels = static_cast<size_t>(stride) * static_cast<size_t>(h);
            src.resize(totalStridePixels);
            std::copy(dst, dst + totalStridePixels, src.begin());
        } catch (...) {
            return JNI_FALSE;
        }
    }

    // Isolated blemish healer
    const int64_t totalPixels = static_cast<int64_t>(w) * static_cast<int64_t>(h);
    if (blemish > 0.02f && w > 6 && h > 6) {
        const int br = (totalPixels > 2000000LL) ? 2 : 3;
        for (int y = br; y < h - br; ++y) {
            const int row = y * stride;
            for (int x = br; x < w - br; ++x) {
                const uint32_t c = src[row + x];
                const int cr = pixR(c);
                const int cg = pixG(c);
                const int cb = pixB(c);
                const bool isSkin = cr > 75 && cg > 35 && cb > 18 && cr > cg && cr > cb && (cr - cg) > 10;
                if (!isSkin) continue;

                const uint32_t p0 = src[(y - br) * stride + x];
                const uint32_t p1 = src[(y + br) * stride + x];
                const uint32_t p2 = src[row + (x - br)];
                const uint32_t p3 = src[row + (x + br)];
                const uint32_t p4 = src[(y - br) * stride + (x - br)];
                const uint32_t p5 = src[(y - br) * stride + (x + br)];
                const uint32_t p6 = src[(y + br) * stride + (x - br)];
                const uint32_t p7 = src[(y + br) * stride + (x + br)];

                const int ar = (pixR(p0) + pixR(p1) + pixR(p2) + pixR(p3) + pixR(p4) + pixR(p5) + pixR(p6) + pixR(p7)) / 8;
                const int ag = (pixG(p0) + pixG(p1) + pixG(p2) + pixG(p3) + pixG(p4) + pixG(p5) + pixG(p6) + pixG(p7)) / 8;
                const int ab = (pixB(p0) + pixB(p1) + pixB(p2) + pixB(p3) + pixB(p4) + pixB(p5) + pixB(p6) + pixB(p7)) / 8;

                const int cLum = (cr * 30 + cg * 59 + cb * 11) / 100;
                const int aLum = (ar * 30 + ag * 59 + ab * 11) / 100;
                const int lDiff = aLum - cLum;
                const int rDiff = (cr - cg) - (ar - ag);
                if ((lDiff >= 12 && lDiff <= 58) || (rDiff >= 12 && rDiff <= 55)) {
                    const float k = blemish * 0.85f;
                    dst[row + x] = packRGBA(
                        clampU8(cr * (1.0f - k) + ar * k),
                        clampU8(cg * (1.0f - k) + ag * k),
                        clampU8(cb * (1.0f - k) + ab * k),
                        pixA(c)
                    );
                }
            }
        }
    }

    // Edge-preserving skin smoothing
    if (smooth > 0.02f && w > 4 && h > 4) {
        const int r = (totalPixels > 2000000LL) ? 1 : 2;
        const float k = smooth * 0.72f;
        const float invK = 1.0f - k;
        for (int y = r; y < h - r; ++y) {
            const int row = y * stride;
            for (int x = r; x < w - r; ++x) {
                const uint32_t c = src[row + x];
                const int cr = pixR(c);
                const int cg = pixG(c);
                const int cb = pixB(c);
                const int maxC = std::max(cr, std::max(cg, cb));
                const int minC = std::min(cr, std::min(cg, cb));
                const bool isSkin = cr > 85 && cg > 40 && cb > 20 && cr > cg && cr > cb && (cr - cg) > 12 && (maxC - minC) > 15;
                if (!isSkin) continue;

                int sr = 0, sg = 0, sb = 0, cnt = 0;
                for (int dy = -r; dy <= r; ++dy) {
                    const int srow = (y + dy) * stride;
                    for (int dx = -r; dx <= r; ++dx) {
                        const uint32_t p = src[srow + x + dx];
                        const int pr = pixR(p);
                        const int pg = pixG(p);
                        const int pb = pixB(p);
                        if (std::abs(pr - cr) + std::abs(pg - cg) + std::abs(pb - cb) < 72) {
                            sr += pr;
                            sg += pg;
                            sb += pb;
                            ++cnt;
                        }
                    }
                }
                if (cnt > 0) {
                    const float ar = static_cast<float>(sr) / cnt;
                    const float ag = static_cast<float>(sg) / cnt;
                    const float ab = static_cast<float>(sb) / cnt;
                    dst[row + x] = packRGBA(
                        clampU8(cr * invK + ar * k),
                        clampU8(cg * invK + ag * k),
                        clampU8(cb * invK + ab * k),
                        pixA(c)
                    );
                }
            }
        }
    }

    // Teeth whitening, red-eye reduction, portrait boost
    for (int y = 0; y < h; ++y) {
        const int row = y * stride;
        for (int x = 0; x < w; ++x) {
            const uint32_t p = dst[row + x];
            int r = pixR(p);
            int g = pixG(p);
            int b = pixB(p);
            const uint8_t a = pixA(p);

            if (whiten > 0.02f) {
                const int lum = (r * 30 + g * 59 + b * 11) / 100;
                if (lum >= 145 && lum <= 242 && r >= g && g >= b && (r - b) >= 14 && (r - b) <= 78 && (r - g) < 32) {
                    const float avg = (r + g + b) / 3.0f;
                    const float desat = whiten * 0.65f;
                    const float lift = whiten * 22.0f;
                    r = clampU8(r * (1.0f - desat) + avg * desat + lift);
                    g = clampU8(g * (1.0f - desat) + avg * desat + lift);
                    b = clampU8(b * (1.0f - desat) + avg * desat + lift + whiten * 8.0f);
                }
            }

            if (reduceRedEye) {
                const float otherAvg = (g + b) * 0.5f;
                if (r > 110 && r > g * 1.65f && r > b * 1.65f && (r - otherAvg) > 55.0f) {
                    r = clampU8(otherAvg);
                }
            }

            if (boost > 0.02f) {
                const float contrast = 1.0f + boost * 0.16f;
                r = clampU8((r - 128.0f) * contrast + 128.0f + boost * 7.0f);
                g = clampU8((g - 128.0f) * contrast + 128.0f + boost * 3.0f);
                b = clampU8((b - 128.0f) * contrast + 128.0f - boost * 2.0f);
            }

            dst[row + x] = packRGBA(static_cast<uint8_t>(r), static_cast<uint8_t>(g), static_cast<uint8_t>(b), a);
        }
    }

    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_glassedit_app_processing_cpp_CroplyNativeBridge_nativeExtractTransparentStampInPlace(
    JNIEnv* env,
    jobject /*thiz*/,
    jobject bitmap,
    jfloat paperR,
    jfloat paperG,
    jfloat paperB,
    jfloat adaptiveBase,
    jfloat feather
) {
    BitmapLockGuard lock(env, bitmap);
    if (!lock.ok()) return JNI_FALSE;

    const int w = lock.width();
    const int h = lock.height();
    const int stride = lock.stridePixels();
    uint32_t* pix = lock.data();
    const float safeFeather = std::max(1.0f, static_cast<float>(feather));

    for (int y = 0; y < h; ++y) {
        const int row = y * stride;
        for (int x = 0; x < w; ++x) {
            const uint32_t p = pix[row + x];
            const int r = pixR(p);
            const int g = pixG(p);
            const int b = pixB(p);
            const int maxC = std::max(r, std::max(g, b));
            const int minC = std::min(r, std::min(g, b));
            const float sat = (maxC > 0) ? static_cast<float>(maxC - minC) / static_cast<float>(maxC) : 0.0f;
            const float lum = (r * 30 + g * 59 + b * 11) / 100.0f;

            const float dr = r - paperR;
            const float dg = g - paperG;
            const float db = b - paperB;
            const float paperDist = std::sqrt(dr * dr + dg * dg + db * db);
            const float effectiveLum = lum - sat * 85.0f;
            const bool nearPaper = paperDist < 28.0f && sat < 0.14f;

            int alpha;
            if (nearPaper || effectiveLum >= adaptiveBase + safeFeather) {
                alpha = 0;
            } else if (effectiveLum <= adaptiveBase - safeFeather) {
                alpha = 255;
            } else {
                alpha = clampU8(((adaptiveBase + safeFeather - effectiveLum) / (safeFeather * 2.0f)) * 255.0f);
            }

            if (alpha == 0) {
                pix[row + x] = 0u;
            } else if (alpha < 235) {
                const float afRaw = alpha / 255.0f;
                const float af = std::max(0.25f, afRaw);
                const uint8_t straightR = clampU8((r - paperR * (1.0f - afRaw)) / af);
                const uint8_t straightG = clampU8((g - paperG * (1.0f - afRaw)) / af);
                const uint8_t straightB = clampU8((b - paperB * (1.0f - afRaw)) / af);
                const uint8_t outA = static_cast<uint8_t>(alpha);
                const uint8_t outR = std::min(outA, clampU8(straightR * afRaw));
                const uint8_t outG = std::min(outA, clampU8(straightG * afRaw));
                const uint8_t outB = std::min(outA, clampU8(straightB * afRaw));
                pix[row + x] = packRGBA(outR, outG, outB, outA);
            } else {
                pix[row + x] = packRGBA(static_cast<uint8_t>(r), static_cast<uint8_t>(g), static_cast<uint8_t>(b), static_cast<uint8_t>(alpha));
            }
        }
    }

    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_glassedit_app_processing_cpp_CroplyNativeBridge_nativeBoxBlurRectInPlace(
    JNIEnv* env,
    jobject /*thiz*/,
    jobject bitmap,
    jint leftIn,
    jint topIn,
    jint rightIn,
    jint bottomIn,
    jint radiusIn
) {
    BitmapLockGuard lock(env, bitmap);
    if (!lock.ok()) return JNI_FALSE;

    const int w = lock.width();
    const int h = lock.height();
    const int stride = lock.stridePixels();
    const int radius = std::clamp(static_cast<int>(radiusIn), 2, 24);
    const int left = std::clamp(static_cast<int>(leftIn), 0, w - 1);
    const int top = std::clamp(static_cast<int>(topIn), 0, h - 1);
    const int right = std::clamp(static_cast<int>(rightIn), left + 1, w);
    const int bottom = std::clamp(static_cast<int>(bottomIn), top + 1, h);
    const int rw = right - left;
    const int rh = bottom - top;
    const int window = radius * 2 + 1;

    uint32_t* pix = lock.data();
    std::vector<uint32_t> tmp;
    try {
        tmp.resize(static_cast<size_t>(rw) * static_cast<size_t>(rh));
    } catch (...) {
        return JNI_FALSE;
    }

    for (int y = 0; y < rh; ++y) {
        const int sy = top + y;
        const int row = sy * stride;
        for (int x = 0; x < rw; ++x) {
            int sr = 0, sg = 0, sb = 0, sa = 0;
            for (int dx = -radius; dx <= radius; ++dx) {
                const int sx = std::clamp(left + x + dx, left, right - 1);
                const uint32_t p = pix[row + sx];
                sr += pixR(p);
                sg += pixG(p);
                sb += pixB(p);
                sa += pixA(p);
            }
            tmp[y * rw + x] = packRGBA(
                clampU8Int(sr / window),
                clampU8Int(sg / window),
                clampU8Int(sb / window),
                clampU8Int(sa / window)
            );
        }
    }

    for (int x = 0; x < rw; ++x) {
        for (int y = 0; y < rh; ++y) {
            int sr = 0, sg = 0, sb = 0, sa = 0;
            for (int dy = -radius; dy <= radius; ++dy) {
                const int sy = std::clamp(y + dy, 0, rh - 1);
                const uint32_t p = tmp[sy * rw + x];
                sr += pixR(p);
                sg += pixG(p);
                sb += pixB(p);
                sa += pixA(p);
            }
            const int dstRow = (top + y) * stride;
            const uint8_t outA = clampU8Int(sa / window);
            pix[dstRow + left + x] = packRGBA(
                std::min(outA, clampU8Int(sr / window)),
                std::min(outA, clampU8Int(sg / window)),
                std::min(outA, clampU8Int(sb / window)),
                outA
            );
        }
    }

    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_glassedit_app_processing_cpp_CroplyNativeBridge_nativeVignetteInPlace(
    JNIEnv* env,
    jobject /*thiz*/,
    jobject bitmap,
    jfloat strengthIn
) {
    BitmapLockGuard lock(env, bitmap);
    if (!lock.ok()) return JNI_FALSE;

    const int w = lock.width();
    const int h = lock.height();
    const int stride = lock.stridePixels();
    const float strength = std::clamp(static_cast<float>(strengthIn), 0.0f, 1.0f);
    if (strength <= 0.001f) return JNI_TRUE;

    uint32_t* pix = lock.data();
    const float cx = w * 0.5f;
    const float cy = h * 0.5f;
    const float maxDistSq = std::max(1.0f, cx * cx + cy * cy);

    for (int y = 0; y < h; ++y) {
        const float dy = y - cy;
        const float dySq = dy * dy;
        const int row = y * stride;
        for (int x = 0; x < w; ++x) {
            const float dx = x - cx;
            const float normDist = std::clamp((dx * dx + dySq) / maxDistSq, 0.0f, 1.0f);
            const float gain = std::max(0.0f, 1.0f - normDist * normDist * strength * 0.78f);
            const uint32_t p = pix[row + x];
            pix[row + x] = packRGBA(
                clampU8(pixR(p) * gain),
                clampU8(pixG(p) * gain),
                clampU8(pixB(p) * gain),
                pixA(p)
            );
        }
    }

    return JNI_TRUE;
}

} // extern "C"
