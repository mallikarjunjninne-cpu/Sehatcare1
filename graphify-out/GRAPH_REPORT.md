# Graph Report - Sehatcare-main  (2026-05-15)

## Corpus Check
- 33 files · ~46,586 words
- Verdict: corpus is large enough that graph structure adds value.

## Summary
- 292 nodes · 571 edges · 21 communities (13 shown, 8 thin omitted)
- Extraction: 78% EXTRACTED · 22% INFERRED · 0% AMBIGUOUS · INFERRED: 124 edges (avg confidence: 0.8)
- Token cost: 0 input · 0 output

## Community Hubs (Navigation)
- [[_COMMUNITY_Community 0|Community 0]]
- [[_COMMUNITY_Community 1|Community 1]]
- [[_COMMUNITY_Community 2|Community 2]]
- [[_COMMUNITY_Community 3|Community 3]]
- [[_COMMUNITY_Community 4|Community 4]]
- [[_COMMUNITY_Community 5|Community 5]]
- [[_COMMUNITY_Community 6|Community 6]]
- [[_COMMUNITY_Community 7|Community 7]]
- [[_COMMUNITY_Community 8|Community 8]]
- [[_COMMUNITY_Community 9|Community 9]]
- [[_COMMUNITY_Community 10|Community 10]]
- [[_COMMUNITY_Community 11|Community 11]]
- [[_COMMUNITY_Community 12|Community 12]]
- [[_COMMUNITY_Community 13|Community 13]]
- [[_COMMUNITY_Community 14|Community 14]]
- [[_COMMUNITY_Community 15|Community 15]]
- [[_COMMUNITY_Community 16|Community 16]]
- [[_COMMUNITY_Community 17|Community 17]]

## God Nodes (most connected - your core abstractions)
1. `ChatbotActivity` - 49 edges
2. `SymptomCheckerActivity` - 25 edges
3. `GemmaLocalManager` - 20 edges
4. `HybridHealthAssistant` - 17 edges
5. `TFLiteDiseaseClassifier` - 11 edges
6. `BertWordPieceTokenizer` - 9 edges
7. `SehatCareSessionStore` - 9 edges
8. `DiseasePredictionClient` - 7 edges
9. `SehatCareUserProfileStore` - 7 edges
10. `ChatMessageAdapter` - 6 edges

## Surprising Connections (you probably didn't know these)
- `ChatbotActivity` --extends--> `AppCompatActivity`  [EXTRACTED]
  app/src/main/java/com/example/sehatapp/ChatbotActivity.java →   _Bridges community 0 → community 7_
- `SymptomCheckerActivity` --extends--> `AppCompatActivity`  [EXTRACTED]
  app/src/main/java/com/example/sehatapp/SymptomCheckerActivity.java →   _Bridges community 7 → community 2_

## Communities (21 total, 8 thin omitted)

### Community 1 - "Community 1"
Cohesion: 0.1
Nodes (5): GemmaLocalManager, PrepareCallback, StreamingCallback, LatestSymptomSession, SehatCareSessionStore

### Community 4 - "Community 4"
Cohesion: 0.16
Nodes (3): AssistantResult, Callback, HybridHealthAssistant

### Community 5 - "Community 5"
Cohesion: 0.12
Nodes (5): AutoCloseable, SehatCareTriageRules, ClassificationResult, Prediction, TFLiteDiseaseClassifier

### Community 6 - "Community 6"
Cohesion: 0.16
Nodes (4): BertWordPieceTokenizer, EncodedInput, ReportItem, SehatCareReportStore

### Community 7 - "Community 7"
Cohesion: 0.12
Nodes (8): AppCompatActivity, EmergencyActivity, HomeActivity, LoginActivity, ProfileActivity, ReportsActivity, SignupActivity, SplashActivity

### Community 8 - "Community 8"
Cohesion: 0.16
Nodes (4): Callback, DiseasePredictionClient, PredictionResult, SehatCareConfig

### Community 9 - "Community 9"
Cohesion: 0.13
Nodes (4): ChatMessage, BotMessageViewHolder, ChatMessageAdapter, UserMessageViewHolder

### Community 10 - "Community 10"
Cohesion: 0.22
Nodes (8): 1. Gemma 4 model file, 2. PubMedBERT / LoRA classifier for Android, code:text (gemma-4-E2B-it.litertlm), code:text (/data/local/tmp/llm/gemma-4-E2B-it.litertlm), code:bash (adb shell mkdir -p /data/local/tmp/llm/), code:text (/sdcard/Download/gemma-4-E2B-it.litertlm), code:text (microsoft/BiomedNLP-PubMedBERT-base-uncased-abstract), SehatCare Trained Model Setup

### Community 12 - "Community 12"
Cohesion: 0.29
Nodes (6): 🚀 Features, 📌 Future Improvements, ⚙️ How to Run the Project, 📂 Project Structure, 🏥 SehatCare App, 🛠️ Tech Stack

### Community 13 - "Community 13"
Cohesion: 0.83
Nodes (3): draw_heart_with_cross(), main(), render_icon()

## Knowledge Gaps
- **11 isolated node(s):** `graphify`, `code:text (gemma-4-E2B-it.litertlm)`, `code:text (/data/local/tmp/llm/gemma-4-E2B-it.litertlm)`, `code:bash (adb shell mkdir -p /data/local/tmp/llm/)`, `code:text (/sdcard/Download/gemma-4-E2B-it.litertlm)` (+6 more)
  These have ≤1 connection - possible missing edges or undocumented components.
- **8 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `ChatbotActivity` connect `Community 0` to `Community 3`, `Community 7`?**
  _High betweenness centrality (0.166) - this node is a cross-community bridge._
- **Why does `SymptomCheckerActivity` connect `Community 2` to `Community 7`?**
  _High betweenness centrality (0.086) - this node is a cross-community bridge._
- **Why does `GemmaLocalManager` connect `Community 1` to `Community 0`, `Community 2`, `Community 4`?**
  _High betweenness centrality (0.077) - this node is a cross-community bridge._
- **What connects `graphify`, `code:text (gemma-4-E2B-it.litertlm)`, `code:text (/data/local/tmp/llm/gemma-4-E2B-it.litertlm)` to the rest of the system?**
  _11 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Community 0` be split into smaller, more focused modules?**
  _Cohesion score 0.12 - nodes in this community are weakly interconnected._
- **Should `Community 1` be split into smaller, more focused modules?**
  _Cohesion score 0.1 - nodes in this community are weakly interconnected._
- **Should `Community 5` be split into smaller, more focused modules?**
  _Cohesion score 0.12 - nodes in this community are weakly interconnected._