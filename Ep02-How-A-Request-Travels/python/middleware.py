"""System Design Ep 2 - the middleware "onion" in plain Python (WSGI, standard library only).

Each middleware wraps the next one: code before calling the next layer runs on the way IN,
code after it runs on the way OUT, in reverse order.  Run: python middleware.py  -> http://localhost:8080/aB3x9Kq
"""
from wsgiref.simple_server import make_server

LINKS = {"aB3x9Kq": "https://learn.microsoft.com/aspnet"}
LOG = []


def endpoint(environ, start_response):                      # 6. endpoint
    code = environ["PATH_INFO"].lstrip("/")
    url = LINKS.get(code)
    if url is None:
        start_response("404 Not Found", [("Content-Type", "text/plain")])
        return [b"not found"]
    start_response("302 Found", [("Location", url)])
    return [b""]


def onion_logger(app):                                       # logs enter / leave
    def mw(environ, start_response):
        LOG.append(f"--> enter {environ['PATH_INFO']}")
        status = {}
        def sr(s, h, *a):
            status["s"] = s
            return start_response(s, h, *a)
        body = app(environ, sr)
        LOG.append(f"<-- leave {environ['PATH_INFO']} {status['s'].split()[0]}")
        print(LOG[-2]); print(LOG[-1])
        return body
    return mw


def exception_handler(app):                                  # 1. catches errors from everything after it
    def mw(environ, start_response):
        try:
            return app(environ, start_response)
        except Exception as ex:  # noqa: BLE001
            start_response("500 Internal Server Error", [("Content-Type", "text/plain")])
            return [f"error: {ex}".encode()]
    return mw


# order matters: the first one registered is the OUTERMOST layer
app = exception_handler(onion_logger(endpoint))

if __name__ == "__main__":
    print("Now listening on: http://localhost:8080")
    make_server("localhost", 8080, app).serve_forever()
