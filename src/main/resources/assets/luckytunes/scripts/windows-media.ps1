# LuckyTunes - Windows media helper
# ---------------------------------------------------------------------------
# What this script does (and nothing else):
#   * It reads the "Windows media session" - the same information Windows shows
#     in its volume / media overlay (title, artist, album, cover, position).
#   * It can send Play/Pause, Next and Previous to the current media player.
#
# How it is used:
#   * LuckyTunes copies this file to  config/luckytunes/windows-media.ps1  and
#     starts it once with:  powershell.exe -NoLogo -NoProfile -NonInteractive
#                           -ExecutionPolicy Bypass -File <that file>
#     ("Bypass" only applies to this single process and is needed because
#     Windows blocks local scripts by default.)
#   * It reads one command per line from standard input (state, thumb, toggle,
#     next, prev, quit) and answers with one line of JSON on standard output.
#   * It does not download anything, does not write files and does not use the
#     network. It exits when Minecraft closes (standard input ends) or on "quit".
#   * You can turn it off in LuckyTunes settings ("Windows media mode").
# ---------------------------------------------------------------------------
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$asTaskGeneric = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
function Await($op, [Type]$t) {
  $task = $asTaskGeneric.MakeGenericMethod($t).Invoke($null, @($op))
  if (-not $task.Wait(3000)) { throw 'timeout' }
  $task.Result
}
$null = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType = WindowsRuntime]
$null = [Windows.Storage.Streams.IRandomAccessStreamWithContentType, Windows.Storage.Streams, ContentType = WindowsRuntime]
$null = [Windows.Storage.Streams.IInputStream, Windows.Storage.Streams, ContentType = WindowsRuntime]
$asStream = [System.IO.WindowsRuntimeStreamExtensions].GetMethod('AsStreamForRead', [Type[]]@([Windows.Storage.Streams.IInputStream]))
$mgr = Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])

function Get-Session {
  $all = $mgr.GetSessions()
  foreach ($s in $all) { if ($s.SourceAppUserModelId -like '*Spotify*') { return $s } }
  return $mgr.GetCurrentSession()
}

function Out-Json($obj) { [Console]::Out.WriteLine(($obj | ConvertTo-Json -Compress)); [Console]::Out.Flush() }

Out-Json @{ ready = $true }
while ($true) {
  $line = [Console]::In.ReadLine()
  if ($null -eq $line -or $line -eq 'quit') { break }
  try {
    $s = Get-Session
    if ($null -eq $s) { Out-Json @{ none = $true }; continue }
    switch ($line) {
      'state' {
        $p = Await ($s.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
        $tl = $s.GetTimelineProperties()
        $info = $s.GetPlaybackInfo()
        $pos = $tl.Position.TotalMilliseconds
        if ($info.PlaybackStatus -eq 'Playing' -and $tl.LastUpdatedTime.Year -gt 2000) {
          $pos += ([DateTimeOffset]::Now - $tl.LastUpdatedTime).TotalMilliseconds
        }
        Out-Json @{
          app = $s.SourceAppUserModelId; title = $p.Title; artist = $p.Artist; album = $p.AlbumTitle
          status = [string]$info.PlaybackStatus; position = [long]$pos
          duration = [long]($tl.EndTime.TotalMilliseconds - $tl.StartTime.TotalMilliseconds)
          hasThumb = ($null -ne $p.Thumbnail)
        }
      }
      'thumb' {
        $p = Await ($s.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
        if ($null -eq $p.Thumbnail) { Out-Json @{ thumb = '' }; continue }
        $rs = Await ($p.Thumbnail.OpenReadAsync()) ([Windows.Storage.Streams.IRandomAccessStreamWithContentType])
        $st = $asStream.Invoke($null, @($rs))
        $ms = New-Object System.IO.MemoryStream
        $st.CopyTo($ms); $st.Dispose()
        Out-Json @{ thumb = [Convert]::ToBase64String($ms.ToArray()) }
      }
      'toggle' { Out-Json @{ ok = (Await ($s.TryTogglePlayPauseAsync()) ([bool])) } }
      'next'   { Out-Json @{ ok = (Await ($s.TrySkipNextAsync()) ([bool])) } }
      'prev'   { Out-Json @{ ok = (Await ($s.TrySkipPreviousAsync()) ([bool])) } }
      default  { Out-Json @{ error = 'unknown' } }
    }
  } catch {
    Out-Json @{ error = [string]$_.Exception.Message }
  }
}
