# SehatCare Trained Model Setup

The Android app now supports a fully offline Gemma 4 flow on device.

Current support:

- free-text symptom input on Android
- offline chatbot analysis with Gemma 4
- doctor recommendation
- "find nearby doctor" through Google Maps

Important:

- `sehatcare_lora` is a LoRA adapter, not an Android-ready model package.
- Android cannot load `adapter_model.safetensors` directly.
- To use your PubMedBERT model on Android without a server, you must merge/export it into a full model and convert it to `.tflite`.

## 1. Gemma 4 model file

For Gemma 4, use a separate on-device model file such as:

```text
gemma-4-E2B-it.litertlm
```

Current Android config expects it at:

```text
/data/local/tmp/llm/gemma-4-E2B-it.litertlm
```

Example install commands for an emulator or connected device:

```bash
adb shell mkdir -p /data/local/tmp/llm/
adb push gemma-4-E2B-it.litertlm /data/local/tmp/llm/gemma-4-E2B-it.litertlm
```

The app also checks:

```text
/sdcard/Download/gemma-4-E2B-it.litertlm
```

and its own app-specific external files `models/` folder.

## 2. PubMedBERT / LoRA classifier for Android

Your current `sehatcare_lora` folder depends on the base model:

```text
microsoft/BiomedNLP-PubMedBERT-base-uncased-abstract
```

So the Android-ready path is:

1. Merge LoRA adapter with the base PubMedBERT model.
2. Export the merged classifier to `.tflite`.
3. Package the tokenizer vocabulary and labels with the app.
4. Let Android run classifier first, then optionally let Gemma explain the result.

Until that conversion is done, the app uses Gemma 4 directly for the full offline analysis flow.
