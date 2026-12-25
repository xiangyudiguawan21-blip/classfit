FROM python:3.11-slim
WORKDIR /stub
ENV TZ=Asia/Shanghai
COPY server.py /stub/server.py
EXPOSE 38089
CMD ["python", "-u", "/stub/server.py"]
