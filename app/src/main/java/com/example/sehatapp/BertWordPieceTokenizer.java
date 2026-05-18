package com.example.sehatapp;

import android.content.Context;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class BertWordPieceTokenizer {
    public static class EncodedInput {
        public final int[] inputIds;
        public final int[] attentionMask;

        public EncodedInput(int[] inputIds, int[] attentionMask) {
            this.inputIds = inputIds;
            this.attentionMask = attentionMask;
        }
    }

    private static final String CLS = "[CLS]";
    private static final String SEP = "[SEP]";
    private static final String PAD = "[PAD]";
    private static final String UNK = "[UNK]";

    private final Map<String, Integer> vocab = new HashMap<>();
    private final int clsId;
    private final int sepId;
    private final int padId;
    private final int unkId;

    public BertWordPieceTokenizer(Context context, String vocabAssetName) throws IOException {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(context.getAssets().open(vocabAssetName), StandardCharsets.UTF_8))) {
            String line;
            int index = 0;
            while ((line = reader.readLine()) != null) {
                vocab.put(line.trim(), index++);
            }
        }

        clsId = idFor(CLS);
        sepId = idFor(SEP);
        padId = idFor(PAD);
        unkId = idFor(UNK);
    }

    public EncodedInput encode(String text, int maxLength) {
        List<Integer> tokenIds = new ArrayList<>();
        tokenIds.add(clsId);

        for (String token : basicTokenize(text)) {
            tokenIds.addAll(wordPieceTokenize(token));
            if (tokenIds.size() >= maxLength - 1) {
                break;
            }
        }

        tokenIds.add(sepId);
        if (tokenIds.size() > maxLength) {
            tokenIds = tokenIds.subList(0, maxLength);
            tokenIds.set(maxLength - 1, sepId);
        }

        int[] inputIds = new int[maxLength];
        int[] attentionMask = new int[maxLength];
        for (int i = 0; i < maxLength; i++) {
            if (i < tokenIds.size()) {
                inputIds[i] = tokenIds.get(i);
                attentionMask[i] = 1;
            } else {
                inputIds[i] = padId;
                attentionMask[i] = 0;
            }
        }

        return new EncodedInput(inputIds, attentionMask);
    }

    private int idFor(String token) {
        Integer id = vocab.get(token);
        if (id == null) {
            throw new IllegalStateException("Missing required token in vocab: " + token);
        }
        return id;
    }

    private List<String> basicTokenize(String text) {
        List<String> tokens = new ArrayList<>();
        String normalized = stripAccents(text.toLowerCase(Locale.US));
        StringBuilder current = new StringBuilder();

        for (int index = 0; index < normalized.length(); index++) {
            char character = normalized.charAt(index);
            if (Character.isWhitespace(character)) {
                flush(current, tokens);
            } else if (isPunctuation(character)) {
                flush(current, tokens);
                tokens.add(String.valueOf(character));
            } else {
                current.append(character);
            }
        }
        flush(current, tokens);
        return tokens;
    }

    private List<Integer> wordPieceTokenize(String token) {
        List<Integer> pieces = new ArrayList<>();
        if (token.isEmpty()) {
            return pieces;
        }

        if (vocab.containsKey(token)) {
            pieces.add(vocab.get(token));
            return pieces;
        }

        int start = 0;
        boolean isBad = false;
        while (start < token.length()) {
            int end = token.length();
            Integer currentPieceId = null;
            while (start < end) {
                String subToken = token.substring(start, end);
                if (start > 0) {
                    subToken = "##" + subToken;
                }
                Integer id = vocab.get(subToken);
                if (id != null) {
                    currentPieceId = id;
                    break;
                }
                end--;
            }

            if (currentPieceId == null) {
                isBad = true;
                break;
            }

            pieces.add(currentPieceId);
            start = end;
        }

        if (isBad) {
            pieces.clear();
            pieces.add(unkId);
        }
        return pieces;
    }

    private String stripAccents(String input) {
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD);
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < normalized.length(); i++) {
            char character = normalized.charAt(i);
            if (Character.getType(character) != Character.NON_SPACING_MARK) {
                builder.append(character);
            }
        }
        return builder.toString();
    }

    private boolean isPunctuation(char character) {
        int type = Character.getType(character);
        return type == Character.CONNECTOR_PUNCTUATION
                || type == Character.DASH_PUNCTUATION
                || type == Character.START_PUNCTUATION
                || type == Character.END_PUNCTUATION
                || type == Character.OTHER_PUNCTUATION
                || type == Character.INITIAL_QUOTE_PUNCTUATION
                || type == Character.FINAL_QUOTE_PUNCTUATION;
    }

    private void flush(StringBuilder current, List<String> tokens) {
        if (current.length() > 0) {
            tokens.add(current.toString());
            current.setLength(0);
        }
    }
}
