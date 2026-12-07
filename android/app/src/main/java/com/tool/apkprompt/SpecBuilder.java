package com.tool.apkprompt;

import java.util.*;

/** Composes the long "build a similar, original app" prompt from collected static facts. */
final class SpecBuilder {
    String name = "?", pkg = "?", version = "?", framework = "?", launcher = "?", minSdk = "?", targetSdk = "?";
    String userPrompt = "";
    List<String> perms = new ArrayList<>(), activities = new ArrayList<>(), services = new ArrayList<>();
    List<String> receivers = new ArrayList<>(), libs = new ArrayList<>(), urls = new ArrayList<>(), endpoints = new ArrayList<>();
    Map<String, String> layouts = new LinkedHashMap<>();           // layout name -> outline
    Map<String, String> colors = new LinkedHashMap<>();            // color name -> value
    Map<String, String> strings = new LinkedHashMap<>();           // string name -> text
    List<String> dartStrings = new ArrayList<>();
    Map<String, Integer> assetCounts = new TreeMap<>();
    List<String> assetSamples = new ArrayList<>();
    List<String> fonts = new ArrayList<>();
    Map<String, List<String>> imageColors = new LinkedHashMap<>();
    List<String> nativeLibs = new ArrayList<>();

    private static void list(StringBuilder s, Collection<String> c, int cap) {
        int i = 0;
        for (String x : c) { if (i++ >= cap) { s.append("- ... (").append(c.size() - cap).append(" more, see ANALYSIS.md)\n"); break; } s.append("- ").append(x).append('\n'); }
        if (c.isEmpty()) s.append("- (none found)\n");
    }

    String build() {
        StringBuilder s = new StringBuilder();
        s.append("# Build an original app inspired by \"").append(name).append("\"\n\n");
        s.append("You are a senior mobile engineer and designer. Below is a static-analysis dossier of an existing Android app. ")
                .append("Use it to build a NEW, ORIGINAL app with a similar purpose, feature set and general layout.\n\n");
        s.append("## 0. Ground rules (read first)\n\n")
                .append("- Create an original product: new name, new logo, new color accents where needed, new copywriting, new artwork, sounds and fonts.\n")
                .append("- Do NOT copy the original's code, images, audio, fonts, text, trademarks or distinctive trade dress. Reproduce only ideas: features, flows, information architecture, general layout concepts.\n")
                .append("- Do not impersonate the original app or its publisher. Package id must be new (e.g. com.yourname.").append("app").append(").\n")
                .append("- If a detail is unknown below, choose a sensible original design and list your assumptions at the end.\n\n");
        s.append("## 1. Identity\n\n- Original app name (for reference only): ").append(name).append("\n- Package: ").append(pkg)
                .append("\n- Version: ").append(version).append("\n- Min/target SDK: ").append(minSdk).append(" / ").append(targetSdk)
                .append("\n- Framework detected: ").append(framework).append("\n- Entry screen: ").append(launcher).append("\n\n");
        s.append("## 2. Recommended stack for the new app\n\n");
        if (framework.startsWith("Flutter")) s.append("The original is Flutter. Build the new app with Flutter (Dart), Material 3, a state-management solution of your choice, and go_router for navigation.\n\n");
        else if (framework.startsWith("React Native")) s.append("The original is React Native. Build with React Native (TypeScript) and React Navigation.\n\n");
        else if (framework.startsWith("Unity")) s.append("The original is a Unity game. Build with Unity (C#) or a lightweight 2D engine.\n\n");
        else s.append("Native Android: Kotlin, Jetpack Compose or XML views, ViewModel, Navigation, Retrofit/OkHttp if networking is needed.\n\n");
        s.append("Libraries seen in the original (hints about capabilities):\n\n"); list(s, libs, 60);
        s.append("\n## 3. Screens and navigation\n\nScreens (activities) found in the manifest:\n\n"); list(s, activities, 80);
        s.append("\nBackground components:\n\n"); list(s, services, 30); list(s, receivers, 20);
        s.append("\n## 4. Detailed UI per screen\n\n");
        if (layouts.isEmpty()) s.append("No native layout files were found (typical for Flutter, Unity and game engines: the UI is drawn at runtime). ")
                .append("Infer screens from section 6 (UI text) and section 3, and ask the user for screenshots before finalizing visuals.\n\n");
        for (Map.Entry<String, String> e : layouts.entrySet())
            s.append("### Layout `").append(e.getKey()).append("`\n\n```\n").append(e.getValue()).append("```\n\n");
        s.append("## 5. Visual design\n\nColor resources (name: value):\n\n");
        List<String> cl = new ArrayList<>();
        for (Map.Entry<String, String> e : colors.entrySet()) cl.add(e.getKey() + ": " + e.getValue());
        list(s, cl, 80);
        if (!imageColors.isEmpty()) {
            s.append("\nDominant colors sampled from images:\n\n");
            for (Map.Entry<String, List<String>> e : imageColors.entrySet()) s.append("- ").append(e.getKey()).append(" -> ").append(String.join(", ", e.getValue())).append('\n');
        }
        s.append("\nFonts used:\n\n"); list(s, fonts, 20);
        s.append("\nUse this palette as inspiration only; define your own theme (primary, secondary, surface, error, light and dark) in a single theme file.\n\n");
        s.append("## 6. UI text and copy (use as a guide to features; rewrite everything)\n\n");
        List<String> sl = new ArrayList<>();
        for (Map.Entry<String, String> e : strings.entrySet()) sl.add(e.getKey() + ": \"" + e.getValue() + "\"");
        list(s, sl, 150);
        if (!dartStrings.isEmpty()) { s.append("\nStrings found inside the Flutter code (heuristic extraction; includes some framework/emoji-label noise, ignore irrelevant lines):\n\n"); list(s, dartStrings, 200); }
        s.append("\n## 7. Capabilities implied by permissions\n\n"); list(s, perms, 60);
        s.append("\nTranslate each permission into a concrete feature and request it only when needed, with a clear rationale screen.\n\n");
        s.append("## 8. Backend / API hints\n\nEndpoints found:\n\n"); list(s, endpoints, 80);
        s.append("\nURLs found in code:\n\n"); list(s, urls, 80);
        s.append("\nDo not call the original service. Design your own backend (or local storage) and document the API contract.\n\n");
        s.append("## 9. Asset inventory (recreate originals, do not copy)\n\n");
        for (Map.Entry<String, Integer> e : assetCounts.entrySet()) s.append("- ").append(e.getKey()).append(": ").append(e.getValue()).append('\n');
        if (!nativeLibs.isEmpty()) { s.append("\nNative libraries:\n\n"); list(s, nativeLibs, 30); }
        s.append("\nExample asset names:\n\n"); list(s, assetSamples, 60);
        s.append("\n## 10. What static analysis cannot tell you\n\n")
                .append("- Exact screen flow, animations, game rules and business logic (especially in Flutter/Unity apps).\n")
                .append("- Real spacing, typography and imagery. Ask the user for screenshots or a screen recording of their own device.\n\n");
        s.append("## 11. Deliverables\n\n")
                .append("1. A complete, buildable project with clear folder structure.\n2. Screens for every item in section 3, with navigation.\n")
                .append("3. A theme file, reusable components, and localization (Arabic and English).\n4. Unit tests for core logic.\n")
                .append("5. A GitHub Actions workflow that builds a debug APK and publishes it in Releases.\n6. A README with setup and an assumptions list.\n\n");
        if (!userPrompt.isEmpty()) s.append("## 12. Extra instructions from the user\n\n").append(userPrompt).append("\n");
        return s.toString();
    }
}
