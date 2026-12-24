using System.Collections.Generic;
using Newtonsoft.Json;
using StreamDockWinUI.Models;
using StreamDockWinUI.Services;
using StreamDockWinUI.ViewModels;
using Xunit;

namespace StreamDockWinUI.Tests;

public class StreamDockCoreTests
{
    [Fact]
    public void UsbAdbMonitor_ParsesOnlyOnlineDevices()
    {
        const string sample = """
            List of devices attached
            R58M123456A	device
            emulator-5554	offline
            ABCD9999	unauthorized
            192.168.1.40:5555	device
            * daemon started successfully *
            """;

        var serials = UsbAdbMonitor.ParseOnlineDeviceSerials(sample);

        Assert.Equal(2, serials.Count);
        Assert.Contains("R58M123456A", serials);
        Assert.Contains("192.168.1.40:5555", serials);
        Assert.DoesNotContain("emulator-5554", serials);
        Assert.DoesNotContain("ABCD9999", serials);
    }

    [Fact]
    public void UsbAdbMonitor_EmptyOutputReturnsEmptySet()
    {
        var serials = UsbAdbMonitor.ParseOnlineDeviceSerials("List of devices attached\r\n");
        Assert.Empty(serials);
    }

    [Theory]
    [InlineData("EpicGamesLauncher.exe", true)]
    [InlineData("FortniteLauncher.exe", true)]
    [InlineData("EasyAntiCheat_EOS.exe", true)]
    [InlineData("RiotClientServices.exe", true)]
    [InlineData("FortniteClient-Win64-Shipping.exe", false)]
    [InlineData("VALORANT-Win64-Shipping.exe", false)]
    [InlineData("obs64.exe", false)]
    public void GameLauncherResolver_IdentifiesWrappersAndRealGames(string exeName, bool expectedWrapper)
    {
        Assert.Equal(expectedWrapper, GameLauncherResolver.IsWrapperOrLauncherExe(exeName));
    }

    [Fact]
    public void ResolvedAppTarget_BuildsCanonicalSpecAndRestartValue()
    {
        var target = new ResolvedAppTarget
        {
            ExeName = "FortniteClient-Win64-Shipping.exe",
            InstallDir = @"C:\Program Files\Epic Games\Fortnite\",
            TitleHint = "Fortnite",
            LaunchPath = "\"C:\\Users\\test\\Desktop\\Fortnite.url\""
        };

        Assert.Equal(
            @"FortniteClient-Win64-Shipping.exe;dir=C:\Program Files\Epic Games\Fortnite;title=Fortnite",
            target.BuildTargetSpec());

        Assert.Equal(
            @"FortniteClient-Win64-Shipping.exe;dir=C:\Program Files\Epic Games\Fortnite;title=Fortnite|C:\Users\test\Desktop\Fortnite.url",
            target.BuildRestartActionValue());
    }

    [Theory]
    [InlineData("WIN_FOCUS:obs64.exe", true)]
    [InlineData("WIN_MINIMIZE:Discord.exe", true)]
    [InlineData("WIN_CLOSE:notepad.exe", true)]
    [InlineData("WIN_RESTART:game.exe|C:\\game.exe", true)]
    [InlineData("C:\\Windows\\notepad.exe", false)]
    [InlineData("", false)]
    public void WindowController_DetectsWindowActions(string value, bool expected)
    {
        Assert.Equal(expected, WindowController.IsWindowAction(value));
    }

    [Theory]
    [InlineData("obs64.exe;dir=C:\\OBS;title=OBS", "obs64.exe")]
    [InlineData("FortniteClient-Win64-Shipping.exe|C:\\Fortnite.url", "FortniteClient-Win64-Shipping.exe")]
    [InlineData("C:\\Tools\\Discord.exe", "Discord.exe")]
    public void WindowController_ExtractsPrimaryExe(string spec, string expectedExe)
    {
        Assert.Equal(expectedExe, WindowController.ExtractPrimaryExeFromSpec(spec));
    }

    [Theory]
    [InlineData("SPOTIFY_PLAY_PAUSE", true)]
    [InlineData("SPOTIFY_MUTE", true)]
    [InlineData("SPOTIFY_OPEN", true)]
    [InlineData("PLAY_PAUSE", false)]
    public void SpotifyController_IdentifiesSpotifyActions(string action, bool expected)
    {
        Assert.Equal(expected, SpotifyController.IsSpotifyAction(action));
    }

    [Theory]
    [InlineData("SELIVE_SCENE:Vertical::CamFull", true)]
    [InlineData("SELIVE_TOGGLE_SOURCE:Vertical::CamFull::Webcam", true)]
    [InlineData("SELIVE_MULTI_TOGGLE:TikTok", true)]
    [InlineData("SCENE:Main", false)]
    public void SeLiveService_IdentifiesSeLiveActions(string action, bool expected)
    {
        Assert.Equal(expected, SeLiveService.IsSeLiveAction(action));
    }

    [Fact]
    public void ProfileAndButtonModel_JsonRoundtripPreservesGridAndSpans()
    {
        var profile = new ProfileModel
        {
            Id = "prof-stream",
            Name = "Streaming",
            GridCols = 5,
            GridRows = 3,
            AutoSwitchProcess = "obs64.exe"
        };
        profile.AutoSwitchButtonIds.Add("btn-1");
        profile.AutoSwitchButtonIds.Add("btn-2");

        Assert.Equal(15, profile.TotalSlots);
        Assert.Equal("3 × 5", profile.GridSizeLabel);

        var button = new ButtonModel(0, "prof-stream")
        {
            Id = "btn-wide",
            Label = "Escena Live",
            ActionType = "OBS_SCENE_SWITCH",
            ActionValue = "SCENE:Gameplay",
            ColSpan = 4,
            RowSpan = 1,
            BackgroundColor = "#16A34A"
        };

        var profileJson = JsonConvert.SerializeObject(profile);
        var restoredProfile = JsonConvert.DeserializeObject<ProfileModel>(profileJson);
        Assert.NotNull(restoredProfile);
        Assert.Equal("prof-stream", restoredProfile!.Id);
        Assert.Equal(5, restoredProfile.GridCols);
        Assert.Equal(3, restoredProfile.GridRows);
        Assert.Equal(2, restoredProfile.AutoSwitchButtonIds.Count);

        var buttonJson = JsonConvert.SerializeObject(button);
        var restoredButton = JsonConvert.DeserializeObject<ButtonModel>(buttonJson);
        Assert.NotNull(restoredButton);
        Assert.Equal(4, restoredButton!.ColSpan);
        Assert.Equal(1, restoredButton.RowSpan);
        Assert.Equal("OBS_SCENE_SWITCH", restoredButton.ActionType);
    }

    [Fact]
    public void CustomVolumeBarModel_DoesNotSerializeRuntimeLiveState()
    {
        var bar = new CustomVolumeBarModel
        {
            Id = "bar-1",
            Kind = "app",
            Target = "Discord.exe",
            Label = "Discord Voice Chat",
            Color = "#5865F2",
            VolumePercent = 42,
            Muted = true,
            PeakPercent = 88
        };

        Assert.Equal("Discord…", bar.ShortLabel);
        Assert.Equal("🎛️", bar.KindBadge);

        var json = JsonConvert.SerializeObject(bar);
        Assert.DoesNotContain("VolumePercent", json);
        Assert.DoesNotContain("PeakPercent", json);
        Assert.DoesNotContain("Muted", json);
    }

    [Fact]
    public void ButtonModel_RotaryDialModeAndFivePresetsWorkCleanly()
    {
        Assert.Equal(5, ButtonModel.CoherentDialPresets.Length);

        var dial = new ButtonModel(3, "prof-edit")
        {
            Id = "dial-scrub",
            ActionType = "NONE",
            ActionValue = "",
            IconName = "none"
        };

        Assert.True(dial.IsDialCompatible);
        dial.IsDialWidget = true;
        Assert.True(dial.IsDialWidget);
        Assert.True(dial.IsConfigured);
        Assert.Equal("SCRUB", dial.DialTarget);
        Assert.Equal("SCRUB", dial.DialPresetKey);

        dial.DialPresetKey = "ZOOM";
        Assert.Equal("ZOOM", dial.DialTarget);
        Assert.Equal("%", dial.DialUnit);
        Assert.Equal(400, dial.DialMax);
        dial.DialValue = 120;
        Assert.Equal("120%", dial.DialDisplayText);
        Assert.Equal("🎛️ 120%", dial.EffectiveBadgeText);

        dial.DialPresetKey = "SCROLL";
        Assert.Equal("SCROLL", dial.DialTarget);

        dial.DialPresetKey = "TAB_SWITCH";
        Assert.Equal("TAB_SWITCH", dial.DialTarget);

        dial.DialPresetKey = "BRUSH_SIZE";
        Assert.Equal("BRUSH_SIZE", dial.DialTarget);
        Assert.Equal("px", dial.DialUnit);
        Assert.Equal(500, dial.DialMax);

        var json = JsonConvert.SerializeObject(dial);
        var restored = JsonConvert.DeserializeObject<ButtonModel>(json);
        Assert.NotNull(restored);
        Assert.True(restored!.IsDialWidget);
        Assert.Equal("BRUSH_SIZE", restored.DialTarget);
        Assert.Equal("px", restored.DialUnit);
    }
}
