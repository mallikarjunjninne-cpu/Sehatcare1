# 🏥 SehatCare App

SehatCare is an Android-based healthcare application designed to help users manage their health efficiently. The app provides features like user authentication, symptom checking, and a simple user interface for healthcare assistance. It integrates **Google's Gemma 4 on-device AI models** via **LiteRT-LM** for private, offline multimodal inference (image, text, audio).

---

## 🚀 Features

- 🔐 User Authentication (Login & Signup)
- 🏠 Home Screen UI
- 🤖 AI Chatbot powered by Gemma 4 on-device
- 🧾 Symptom Checker with AI
- 📱 Android-based mobile application
- 🧠 **On-device AI** — text, image, and audio processing (no internet needed)

---

## 🛠️ Tech Stack

- Java / Kotlin (Android)
- Android Studio
- XML (UI Design)
- Firebase (planned / optional)
- Git & GitHub (version control)
- **LiteRT-LM** (Google's on-device ML runtime)
- **Gemma 4 E2B** — multimodal AI model

---

## 📂 Project Structure

SehatCare/
│
├── app/
├── gradle/
├── build.gradle
├── settings.gradle


---

## ⚙️ How to Run the Project

1. Clone the repository:

```
git clone https://github.com/ash1407/sehatapk.git
```

2. Open in Android Studio

3. Sync Gradle

4. Run on Emulator or Physical Device

---

## 🤖 On-Device AI — Gemma 4 Models (LiteRT-LM)

This app uses **Google Gemma 4** — a lightweight, state-of-the-art open model family that runs entirely **on-device** via **LiteRT-LM**.

- **Multimodal**: Supports **text, images, and audio** input
- **Offline**: Fully private, no internet or API key required
- **Runtime**: LiteRT-LM (TensorFlow Lite-based, by Google)
- **License**: Apache 2.0 (free for commercial use)

### 📥 Download Links

| Model | Parameters | File Size | Use Case | HuggingFace Link |
|-------|-----------|-----------|----------|-----------------|
| **Gemma 4 E2B-it** (Edge 2B) | ~2B | ~3.66 GB (0.8 GB text weights) | ✅ **Phone — Recommended** | [🔗 litert-community/gemma-4-E2B-it-litert-lm](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm) |
| **Gemma 4 E4B-it** (Edge 4B) | ~4B | ~7.5 GB | Tablet / Desktop | [🔗 litert-community/gemma-4-E4B-it-litert-lm](https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm) |

### 📱 Recommended model for phones: `gemma-4-E2B-it-litert-lm`

This is the **smallest, most optimized** variant — perfect for mobile deployment:
- Mixed quantization (2-bit / 4-bit / 8-bit) for minimal memory footprint
- Vision and audio models loaded on-demand to save RAM
- Runs on Android, iOS, Windows, Linux, macOS, IoT, and Web

### 🚀 Quick Setup

```bash
# Install LiteRT-LM CLI
pip install litert-lm

# Download and run the model
litert-lm run \
  --from-huggingface-repo=litert-community/gemma-4-E2B-it-litert-lm \
  model.litertlm \
  --prompt="Check my symptoms: I have a fever and headache"
```

---

## 📌 Future Improvements

- 🧠 AI-based disease prediction (Gemma 4 powered)
- 📍 Nearby doctor suggestions
- 📊 Health reports tracking
- 🔗 Backend integration (Firebase / API)
- 🗣️ Voice-based chatbot with Gemma 4 audio support