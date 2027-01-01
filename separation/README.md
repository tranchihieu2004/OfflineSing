# Tách giọng

Phần thử nghiệm cho thanh trượt giảm giọng. Module này chưa được gắn vào app.

## Model đang đo

Tải từ [release `source-separation-models` của sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx/releases/tag/source-separation-models).
Checksum trùng với `checksum.txt` của release đó. Model không nằm trong kho mã.

| Model | File tải về | SHA-256 | Giấy phép trọng số |
|---|---|---|---|
| Spleeter 2 stems (fp16), 2 x 19,7 MB | `sherpa-onnx-spleeter-2stems-fp16.tar.bz2` | `d54561979bd2e08a51e7dbd99ac36bb47564e089eefd403636dbca93e811bba2` | [Kho Spleeter](https://github.com/deezer/spleeter) ghi MIT cho mã nguồn |
| MDX-Net 9482, 29,7 MB | `UVR_MDXNET_9482.onnx` | `9d78f8566fa8198065214ab628be1de966a500c57786695aa4b13e2b27a7727d` | Không thấy ghi riêng |
| MDX-Net Voc FT, 66,8 MB | `UVR-MDX-NET-Voc_FT.onnx` | `e411182ce2c53541fefdcc99a8f46f2fe03978eb22038b9497c1d9d95a00fad4` | Không thấy ghi riêng |

Giấy phép MIT của [Ultimate Vocal Remover](https://github.com/Anjok07/ultimatevocalremovergui) chỉ áp dụng
cho mã của họ, không áp dụng cho model. Cần xem lại giấy phép trước khi chia sẻ app cho người khác.

Đoạn nhạc thử `qi-feng-le-zh.wav` lấy từ cùng release, SHA-256
`90a083c7d59699c47497e02f807a6c311d4fa0758c88ec64073efd2ff865f2c3`.

## Lệnh

```bash
scripts/fetch_separation_models.sh                  # tải model vào separation/models
python scripts/separate_reference.py reference      # kết quả chuẩn từ sherpa-onnx (cần numpy, sherpa-onnx, ffmpeg)
./gradlew :separation:testDebugUnitTest             # so mã Kotlin với kết quả chuẩn, chạy trên máy tính
scripts/benchmark_separation.sh                     # đo tốc độ trên điện thoại đang cắm
```

Nghe thử bản đã bỏ giọng:

```bash
python scripts/separate_reference.py listen bai-hat.mp3 --out testdata/private/ket-qua
```

## Hai điểm khác với sherpa-onnx

- Metadata của Spleeter ghi 41000 Hz, trong khi [cấu hình gốc](https://github.com/deezer/spleeter/blob/master/configs/2stems/base_config.json)
  là 44100 Hz. Mã ở đây dùng 44100 Hz.
- Spleeter được đệm một cửa sổ im lặng ở hai đầu. Không đệm thì các mẫu đầu và cuối có biên độ rất lớn.
