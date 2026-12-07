FROM python:3.12-slim
RUN apt-get update && apt-get install -y --no-install-recommends openjdk-17-jdk-headless wget unzip zip file grep ca-certificates && rm -rf /var/lib/apt/lists/*
RUN wget -q https://github.com/skylot/jadx/releases/download/v1.5.0/jadx-1.5.0.zip -O /tmp/j.zip \
 && unzip -q /tmp/j.zip -d /opt/jadx && rm /tmp/j.zip && ln -s /opt/jadx/bin/jadx /usr/local/bin/jadx
RUN wget -q https://github.com/iBotPeaches/Apktool/releases/download/v2.9.3/apktool_2.9.3.jar -O /opt/apktool.jar
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY app.py .
COPY rea ./rea
CMD gunicorn -b 0.0.0.0:${PORT:-8080} -t 900 app:app
