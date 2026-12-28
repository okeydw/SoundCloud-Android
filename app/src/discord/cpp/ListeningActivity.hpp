#pragma once

#include <cstdint>
#include <string>

inline std::string statusText(const std::string& value) {
    size_t codePoints = 0;
    for (unsigned char ch : value) {
        if ((ch & 0xc0) != 0x80) ++codePoints;
    }
    if (codePoints == 1 && value.size() <= 125) return value + "\xE2\x80\x8B";
    if (value.size() <= 128) return value;
    size_t end = 128;
    while (end && (static_cast<unsigned char>(value[end]) & 0xc0) == 0x80) --end;
    return value.substr(0, end);
}

inline discordpp::Activity listening(const std::string& name, const std::string& details,
                                     const std::string& state, const std::string& url,
                                     const std::string& artwork, int64_t startMs, int64_t endMs) {
    discordpp::Activity activity;
    activity.SetType(discordpp::ActivityTypes::Listening);
    activity.SetName(statusText(name));
    if (!details.empty()) activity.SetDetails(statusText(details));
    if (!state.empty()) activity.SetState(statusText(state));
    if (name != "SoundCloud" && name == details) activity.SetStatusDisplayType(discordpp::StatusDisplayTypes::Details);
    else if (name != "SoundCloud" && name == state) activity.SetStatusDisplayType(discordpp::StatusDisplayTypes::State);
    if (!artwork.empty()) {
        discordpp::ActivityAssets assets;
        assets.SetLargeImage(artwork);
        activity.SetAssets(assets);
    }
    if (startMs > 0 && endMs > startMs) {
        discordpp::ActivityTimestamps timestamps;
        timestamps.SetStart(static_cast<uint64_t>(startMs));
        timestamps.SetEnd(static_cast<uint64_t>(endMs));
        activity.SetTimestamps(timestamps);
    }
    if (!url.empty() && url.size() <= 512) {
        discordpp::ActivityButton button;
        button.SetLabel("SoundCloud");
        button.SetUrl(url);
        activity.AddButton(button);
    }
    return activity;
}
