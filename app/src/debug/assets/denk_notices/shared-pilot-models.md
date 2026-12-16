# DENK ortak pilot model ve çalışma zamanı bildirimleri

| Dosya | SHA-256 | Köken |
| --- | --- | --- |
| denk24/det.onnx | 4d97c44a20d30a81aad087d6a396b08f786c4635742afc391f6621f5c6ae78ae | Baidu/PaddleOCR PP-OCRv5 mobil tespit, RapidOCR ONNX v3.10.0 |
| denk24/rec.onnx | b20bd37c168a570f583afbc8cd7925603890efbcdc000a59e22c269d160b5f5a | Baidu/PaddleOCR PP-OCRv5 Latin mobil tanıma, RapidOCR ONNX v3.10.0 |
| denk39/roles.onnx | f842151265ae619b6f383a95c1c0903a54aba4cdd8be5c32b167fadeca7ad0c8 | DENK-30, Megvii YOLOX Nano üzerine DENK tarafından ince ayar ve ONNX aktarımı |
| denk39/relations.onnx | 4fd55e16ea519427b0f55bc0accce7b4950035f513b2c625955b2803d7bbea0a | DENK-31, DENK tarafından SCU etiketleri ve yerel PP-OCRv5 kanıtlarıyla eğitildi |
| onnxruntime-android-1.23.2.aar | 82048d1f462218adae4ba76477089ab0ba76093d84f733540066db1a8ba6b827 | Microsoft ONNX Runtime Android 1.23.2 |

PaddleOCR ve RapidOCR atfı `rapid-model-licenses.md` dosyasında. İki modelin SHA-256 değeri RapidOCR kayıt defteriyle aynı. [RapidOCR kaynak kaydı](https://github.com/RapidAI/RapidOCR/blob/main/python/rapidocr/default_models.yaml) · [Model lisans bildirimi](https://rapidai.github.io/RapidOCRDocs/latest/en/model_licenses/)

DENK-30 başlangıç ağırlığı resmî Megvii YOLOX Nano `0.1.1rc0/yolox_nano.pth` COCO checkpoint’i. SHA-256 `cd28f55fbbc1829f99d9ac9b38a16d259a22889739c8728ea877610201feff7b`. DENK-30, ince ayar ve ONNX dışa aktarımıyla değiştirilmiş bir modeldir. DENK-30/31 veri atfı, SCU-CENG Turkish Receipt Dataset revizyonu `f88a3cbf8c04be5e86460b7f19c5e11fa14df305`. Görüntüler, etiketler ve eğitim checkpoint'leri depoya eklenmedi. [YOLOX checkpoint sürümü](https://github.com/Megvii-BaseDetection/YOLOX/releases/tag/0.1.1rc0) · [YOLOX Apache-2.0](https://github.com/Megvii-BaseDetection/YOLOX/blob/main/LICENSE) · [SCU-CENG MIT](https://github.com/SCU-CENG/Receipt-Dataset/blob/f88a3cbf8c04be5e86460b7f19c5e11fa14df305/LICENSE)

Apache-2.0 ve SCU MIT metinleri bu dizindedir. Microsoft MIT ve bağımlılık bildirimleri `orth-runtime-MIT.txt` ve `orth-third-party.txt` olarak paketlenir. [ONNX Runtime MIT](https://github.com/microsoft/onnxruntime/blob/v1.23.2/LICENSE)
