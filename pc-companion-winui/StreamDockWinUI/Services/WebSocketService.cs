using System;
using System.IO;
using System.Net.WebSockets;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using Newtonsoft.Json;

namespace StreamDockWinUI.Services
{
    public class WebSocketService : IDisposable
    {
        private ClientWebSocket _webSocket;
        private readonly Uri _serverUri;
        private readonly SemaphoreSlim _sendLock = new(1, 1);
        private readonly SemaphoreSlim _connectLock = new(1, 1);
        private readonly CancellationTokenSource _lifecycleCts = new();
        private Task? _reconnectLoopTask;
        private int _disposed;

        public event Action<string>? OnMessageReceived;
        public event Action? OnConnected;
        public event Action? OnDisconnected;

        public bool IsConnected => _webSocket.State == WebSocketState.Open;

        public WebSocketService(string url = "ws://127.0.0.1:8081/ws")
        {
            _serverUri = new Uri(url);
            _webSocket = new ClientWebSocket();
        }

        public void StartAutoReconnect()
        {
            if (_reconnectLoopTask != null || Volatile.Read(ref _disposed) == 1)
                return;

            _reconnectLoopTask = Task.Run(() => ReconnectLoopAsync(_lifecycleCts.Token));
        }

        private async Task ReconnectLoopAsync(CancellationToken token)
        {
            int delayMs = 800;
            while (!token.IsCancellationRequested)
            {
                if (_webSocket.State != WebSocketState.Open)
                {
                    bool connected = await ConnectAsync(token).ConfigureAwait(false);
                    if (connected)
                    {
                        delayMs = 800;
                    }
                    else
                    {
                        delayMs = Math.Min(delayMs * 2, 5000);
                    }
                }

                try
                {
                    await Task.Delay(delayMs, token).ConfigureAwait(false);
                }
                catch (OperationCanceledException)
                {
                    break;
                }
            }
        }

        public async Task<bool> ConnectAsync(CancellationToken cancellationToken = default)
        {
            if (Volatile.Read(ref _disposed) == 1)
                return false;

            if (_webSocket.State == WebSocketState.Open)
                return true;

            await _connectLock.WaitAsync(cancellationToken).ConfigureAwait(false);
            try
            {
                if (_webSocket.State == WebSocketState.Open)
                    return true;

                try
                {
                    _webSocket.Dispose();
                }
                catch
                {
                }

                var newSocket = new ClientWebSocket();
                newSocket.Options.KeepAliveInterval = TimeSpan.FromSeconds(15);
                var localToken = ReadLocalSessionToken();
                if (!string.IsNullOrEmpty(localToken))
                {
                    newSocket.Options.SetRequestHeader("X-StreamDock-Token", localToken);
                }
                using var timeoutCts = CancellationTokenSource.CreateLinkedTokenSource(cancellationToken, _lifecycleCts.Token);
                timeoutCts.CancelAfter(TimeSpan.FromSeconds(3));

                await newSocket.ConnectAsync(_serverUri, timeoutCts.Token).ConfigureAwait(false);
                _webSocket = newSocket;
                _ = Task.Run(() => ListenLoopAsync(newSocket, _lifecycleCts.Token));
                OnConnected?.Invoke();
                return true;
            }
            catch
            {
                return false;
            }
            finally
            {
                _connectLock.Release();
            }
        }

        public static string? ReadLocalSessionToken()
        {
            try
            {
                var localAppData = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
                if (string.IsNullOrWhiteSpace(localAppData))
                    return null;
                var tokenPath = Path.Combine(localAppData, "StreamDockPro", "local_session.token");
                if (!File.Exists(tokenPath))
                    return null;
                var raw = File.ReadAllText(tokenPath).Trim();
                return string.IsNullOrEmpty(raw) ? null : raw;
            }
            catch
            {
                return null;
            }
        }

        public async Task<bool> SendMessageAsync(object payload, CancellationToken cancellationToken = default)
        {
            if (Volatile.Read(ref _disposed) == 1)
                return false;

            if (_webSocket.State != WebSocketState.Open)
            {
                var connected = await ConnectAsync(cancellationToken).ConfigureAwait(false);
                if (!connected)
                    return false;
            }

            var json = JsonConvert.SerializeObject(payload);
            var bytes = Encoding.UTF8.GetBytes(json);

            await _sendLock.WaitAsync(cancellationToken).ConfigureAwait(false);
            try
            {
                var socket = _webSocket;
                if (socket.State != WebSocketState.Open)
                    return false;

                await socket.SendAsync(
                    new ArraySegment<byte>(bytes),
                    WebSocketMessageType.Text,
                    true,
                    cancellationToken
                ).ConfigureAwait(false);
                return true;
            }
            catch
            {
                return false;
            }
            finally
            {
                _sendLock.Release();
            }
        }

        private async Task ListenLoopAsync(ClientWebSocket socket, CancellationToken cancellationToken)
        {
            var buffer = new byte[8192];
            try
            {
                while (socket.State == WebSocketState.Open && !cancellationToken.IsCancellationRequested)
                {
                    using var ms = new MemoryStream();
                    WebSocketReceiveResult result;
                    do
                    {
                        result = await socket.ReceiveAsync(new ArraySegment<byte>(buffer), cancellationToken).ConfigureAwait(false);
                        if (result.MessageType == WebSocketMessageType.Close)
                        {
                            try
                            {
                                await socket.CloseAsync(WebSocketCloseStatus.NormalClosure, "Closing", CancellationToken.None).ConfigureAwait(false);
                            }
                            catch
                            {
                            }
                            return;
                        }
                        ms.Write(buffer, 0, result.Count);
                    }
                    while (!result.EndOfMessage);

                    if (result.MessageType == WebSocketMessageType.Text)
                    {
                        ms.Seek(0, SeekOrigin.Begin);
                        using var reader = new StreamReader(ms, Encoding.UTF8);
                        var message = await reader.ReadToEndAsync().ConfigureAwait(false);
                        OnMessageReceived?.Invoke(message);
                    }
                }
            }
            catch
            {
            }
            finally
            {
                OnDisconnected?.Invoke();
            }
        }

        public void Dispose()
        {
            if (Interlocked.Exchange(ref _disposed, 1) == 1)
                return;

            try { _lifecycleCts.Cancel(); } catch { }
            try { _webSocket.Abort(); } catch { }
            try { _webSocket.Dispose(); } catch { }
            _sendLock.Dispose();
            _connectLock.Dispose();
            _lifecycleCts.Dispose();
        }
    }
}
